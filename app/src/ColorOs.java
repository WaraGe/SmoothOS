package dev.warage.smoothos;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * SmoothOS on ColorOS 17 (OPD2515): both modes.
 *
 * <ul>
 *   <li><b>No root (stock, adb shell helper):</b> the 120 Hz vote through OplusDisplayModeService
 *       (service call oplusscreenmode 4 i32 1 i32 3), the refresh-rate settings through the helper's
 *       shell rights, and automatic re-voting (in Broker) when the screen drops during interpolation.
 *       TouchIdle itself cannot be disabled: the JSON sits on a read-only partition and is read once at boot.</li>
 *   <li><b>Temporary root (su):</b> TouchIdle unlock: a validated copy of
 *       /my_product/etc/oplus_vrr_config.json is bind-mounted in PID 1's mount namespace
 *       (nsenter -t 1 -m) and a soft reboot (setprop ctl.restart zygote) is sent. One-tap restore umounts it.
 *       The original file is never overwritten; a cold reboot returns to stock.</li>
 * </ul>
 *
 * <p>Not verified on a real OPD2515 (stock or temporary root) yet; only code and JVM tests exist.
 */
final class ColorOs {
    static final String PREF_ORIG = "vrrOrig_";
    static final String PREF_VAL = "vrr_";

    // Last known state, refreshed by read(Context) and diagnose(Context) on background threads.
    static volatile boolean rootChecked, rootOk, mounted, busy;
    static volatile String mountLine = "";
    static volatile Vrr.Patch keys = new Vrr.Patch();
    static volatile String visibleJson = "";
    static volatile Vrr.VrrState vrr = new Vrr.VrrState();
    static volatile String diag = "";
    static volatile String diagAt = "";
    static volatile float hz, maxHz;
    static volatile float[] supportedHZ = new float[0];
    static volatile Vrr.ActiveMode activeMode = new Vrr.ActiveMode();
    static volatile Vrr.DisplayDump displayDump = new Vrr.DisplayDump();
    static volatile Vrr.Timestats timestats = new Vrr.Timestats();
    /** v0.0.6: the 120Hz Doctor verdict built from the cached reads and local settings (no process). */
    static volatile Vrr.Doctor doctor = new Vrr.Doctor();
    /** Why the last timestats read failed (shown next to the measurement result). */
    static volatile String timestatsNote = "";
    static volatile long timestatsAt, timestatsStartedAt;
    /** v0.0.5: the in-app reboot banner after a reboot (no extra permission, in-app only). */
    static volatile boolean rebootBanner;
    static volatile int rebootPresetCount;
    static volatile long lastActionAt;
    static volatile String lastProblem = "";
    /** v0.1.0: device environment line (manufacturer/model/Android/oplusrom/ota) kept from the last diagnostics; no serial. */
    static volatile String romEnv = "";
    // v1.0.0 (글로벌롬 안전 확인): the last diagnose run's `dumpsys oplus_vrr_service` answer was empty — a ROM
    // without the ColorOS VRR service (a global build or another ROM). The report shows the safe guidance line.
    static volatile boolean serviceMissing;

    /** v1.0.0: true when the last diagnostics read found no oplus_vrr_service answer. */
    static boolean vrrServiceMissing() {
        return serviceMissing;
    }
    /** v0.1.2 (self discovery, qoqoqi 0.24): battery temperature (°C), NaN until read; cached for 20 s. */
    static volatile float batteryTempC = Float.NaN;
    /** v0.1.5: where batteryTempC came from — "sysfs", "dumpsys" (the helper's reading) or "broadcast" (the app's). */
    static volatile String batterySource = "";
    /** v0.2.9: why batteryTempC is unconfirmed after expiring (Vrr.BATTERY_AGE_*; 0 fresh or never read). */
    static volatile int batteryStaleKind;
    /** v0.2.9: age in ms of the last good battery reading (>= 0), -1 when none is on record. */
    static volatile long batteryStaleAgeMs = -1L;
    private static volatile long batteryTempAt;

    // v0.0.9: Doctor check history (at most 16 snapshots, local SharedPreferences only, no new permission).
    private static final Object HIST_LOCK = new Object();
    private static final String PREF_HISTORY = "doctorHistory";
    private static Vrr.History hist = new Vrr.History();  // guarded by HIST_LOCK
    private static volatile boolean histLoaded;
    private static volatile java.util.List<Vrr.Snapshot> histEntries = java.util.Collections.emptyList();

    // v0.1.6: recent state-transition event timeline (at most 12 events, local SharedPreferences only, no new permission).
    private static final Object EV_LOCK = new Object();
    private static final String PREF_EVENTS = "eventTimeline";
    private static final String PREF_EV_SEEN = "evSeen", PREF_EV_REVOTES = "evRevotes", PREF_EV_PAUSED = "evThermalPaused", PREF_EV_ACTIVE = "evActive";
    private static java.util.List<Vrr.Event> evList = new java.util.ArrayList<>();  // guarded by EV_LOCK
    private static volatile boolean evLoaded;
    private static volatile java.util.List<Vrr.Event> evEntries = java.util.Collections.emptyList();

    /** One busy flag for every ColorOS action; compareAndSet closes the check-then-set race between taps/threads. */
    private static final java.util.concurrent.atomic.AtomicBoolean LOCK = new java.util.concurrent.atomic.AtomicBoolean();

    private static boolean acquire() {
        if (!LOCK.compareAndSet(false, true)) return false;
        busy = true;
        return true;
    }

    private static void release() {
        busy = false;
        LOCK.set(false);
    }

    static final class R {
        final int code;
        final String out, err;

        R(int code, String out, String err) {
            this.code = code;
            this.out = out == null ? "" : out;
            this.err = err == null ? "" : err;
        }

        boolean ok() {
            return code == 0;
        }

        String text() {
            return out.trim().isEmpty() ? err.trim() : out.trim();
        }
    }

    static SharedPreferences prefs(Context c) {
        return SafePrefs.of(c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE));
    }

    // ------------------------------------------------------------------ processes

    /** Bounded, thread-safe sink for a child's output (the reader thread writes while the caller may read on timeout). */
    private static final class Sink {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        synchronized void write(byte[] b, int off, int len) {
            final int room = 512 * 1024 - out.size();
            if (room > 0) out.write(b, off, Math.min(len, room));
        }

        synchronized String text() {
            // v0.1.9 audit: ByteArrayOutputStream.toString(Charset) is API 33; minSdk is 31 (Android 12/12L).
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static R exec(String[] argv, String stdin, int timeoutSec) {
        Process p = null;
        try {
            p = new ProcessBuilder(argv).start();
            final Sink out = new Sink(), err = new Sink();
            final Thread ro = reader(p.getInputStream(), out), re = reader(p.getErrorStream(), err);
            try (OutputStream os = p.getOutputStream()) {
                if (stdin != null) os.write(stdin.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                // the process may end before reading; its exit code says what happened
            }
            final boolean done = p.waitFor(Math.max(1, timeoutSec), TimeUnit.SECONDS);
            if (!done) {
                // v0.0.5 audit: really end a hung child (destroy, wait, then forcibly) so no process is left behind.
                p.destroy();
                try {
                    if (!p.waitFor(1, TimeUnit.SECONDS)) p.destroyForcibly();
                } catch (InterruptedException e) {
                    p.destroyForcibly();
                    Thread.currentThread().interrupt();  // v0.2.0 audit: do not lose the interrupt flag while cleaning up
                }
                return new R(-1, out.text(), "timeout");
            }
            ro.join(1000);
            re.join(1000);
            return new R(p.exitValue(), out.text(), err.text());
        } catch (IOException e) {
            return new R(-2, "", e.getClass().getSimpleName() + ": " + e.getMessage());
        } catch (InterruptedException e) {
            // v0.0.5 audit: an interrupted wait must not leave the child running.
            if (p != null) p.destroyForcibly();
            Thread.currentThread().interrupt();
            return new R(-3, "", "interrupted");
        }
    }

    private static Thread reader(InputStream in, Sink to) {
        final Thread t = new Thread(() -> {
            final byte[] b = new byte[8192];
            try (InputStream s = in) {
                for (int n; (n = s.read(b)) > 0; ) to.write(b, 0, n);
            } catch (IOException ignored) {
            }
        });
        t.setDaemon(true);
        try {
            t.start();
        } catch (RuntimeException | Error e) {
            // v0.1.5 audit: a reader thread that cannot start must not throw out of exec(); the child's output is lost,
            // its exit code still decides the result (join on an unstarted thread returns at once).
        }
        return t;
    }

    /** Runs a fixed script through temporary root. `cmd` is always a constant built by this app, never user text. */
    static R su(String cmd, String stdin, int timeoutSec) {
        R r = exec(new String[]{"su", "-c", cmd}, stdin, timeoutSec);
        if (r.code == -2) r = exec(new String[]{"/system/bin/su", "-c", cmd}, stdin, timeoutSec);
        return r;
    }

    /** v0.1.2 audit: one su check at a time (its own lock, not the class monitor, so noteVote/status never wait on su). */
    private static final Object ROOT_LOCK = new Object();

    static boolean checkRoot(boolean fresh) {
        if (!fresh && rootChecked) return rootOk;
        synchronized (ROOT_LOCK) {
            if (!fresh && rootChecked) return rootOk;
            final R r = su("id -u", null, 10);
            rootOk = r.ok() && r.out.trim().matches("(?s).*\\b0\\b.*");
            rootChecked = true;
            return rootOk;
        }
    }

    // ------------------------------------------------------------------ state

    /** Cheap, no process: current and maximum refresh rate of the default display, and its supported rates. */
    static void readDisplay(Context c) {
        try {
            final DisplayManager dm = c.getSystemService(DisplayManager.class);
            final Display d = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (d == null) {
                // v0.0.6 audit: no display means no rates; do not keep an old list
                hz = 0f;
                maxHz = 0f;
                supportedHZ = new float[0];
                return;
            }
            // v0.0.5 audit: a NaN/absurd rate must not poison maxHz through Math.max.
            final float cur = d.getRefreshRate();
            final float nextHz = cur > 0f && !Float.isNaN(cur) && cur <= 1000f ? cur : 0f;
            float mx = 0;
            float[] rates = new float[0];
            final Display.Mode[] modes = d.getSupportedModes();
            if (modes != null) {
                final float[] found = new float[modes.length];
                int n = 0;
                for (Display.Mode m : modes) {
                    if (m == null) continue;
                    final float r = m.getRefreshRate();
                    if (r > 0f && !Float.isNaN(r) && r <= 1000f) {
                        found[n++] = r;
                        mx = Math.max(mx, r);
                    }
                }
                rates = java.util.Arrays.copyOf(found, n);
            }
            // v0.1.3 audit: publish hz, supportedHZ and maxHz together at the end, so an exception half-way through
            // can never leave a mixed old/new snapshot for the once-a-second UI refresh.
            hz = nextHz;
            supportedHZ = rates;
            maxHz = mx;
        } catch (RuntimeException ignored) {
        }
    }

    static boolean isMounted() {
        final R r = su("NS=/system/bin/nsenter; [ -x \"$NS\" ] || NS=nsenter; \"$NS\" -t 1 -m mount 2>/dev/null | grep -F ' " + Vrr.DST + " ' || true", null, 12);
        mountLine = r.out.trim();
        mounted = mountLine.contains(" " + Vrr.DST + " ");
        return mounted;
    }

    /** What system_server sees through PID 1's mount namespace (the patched copy while mounted). */
    static String readVisible() {
        final R r = su("NS=/system/bin/nsenter; [ -x \"$NS\" ] || NS=nsenter; \"$NS\" -t 1 -m cat " + Vrr.DST, null, 12);
        if (r.ok() && !r.out.isEmpty()) return r.out;
        final R s = su("cat " + Vrr.DST, null, 12);
        return s.ok() ? s.out : "";
    }

    /** The untouched stock file, for building a patch from the live ROM values. */
    static String readOriginal(boolean isMounted) {
        if (isMounted) {
            final R b = su("cat " + Vrr.BACKUP, null, 12);
            if (b.ok() && !b.out.isEmpty()) return b.out;
        }
        final R r = su("cat " + Vrr.DST, null, 12);
        return r.ok() ? r.out : "";
    }

    static String dumpsysVrr() {
        serviceMissing = false;  // v1.0.0: only set when the system itself says the service cannot be found
        if (Link.alive()) {
            final Bundle b = Link.shell(Vrr.OP_DUMPSYS_VRR, null, null);
            if (b != null) {
                final String out = b.getString("out", "");
                final String err = b.getString("err", "");
                if (b.getInt("exit", -1) == 0 && out != null && out.length() > 0) return out;
                if (Vrr.serviceNotFound(out) || Vrr.serviceNotFound(err)) {
                    serviceMissing = true;  // the helper reached dumpsys and the ROM has no oplus_vrr_service
                    return "";
                }
            }
        }
        if (checkRoot(false)) {
            final R r = su("dumpsys oplus_vrr_service", null, 15);
            if (r.ok() && !r.out.isEmpty()) return r.out;
            if (Vrr.serviceNotFound(r.out) || Vrr.serviceNotFound(r.err)) {
                serviceMissing = true;
                return "";
            }
        }
        final R r = exec(new String[]{"/system/bin/dumpsys", "oplus_vrr_service"}, null, 15);
        if (r.ok() && !r.out.isEmpty()) return r.out;
        if (Vrr.serviceNotFound(r.out) || Vrr.serviceNotFound(r.err)) serviceMissing = true;
        return r.ok() ? r.out : "";
    }

    /** `dumpsys display` filtered to mActiveModeId/mDefaultModeId and PRIORITY_* vote lines (v0.0.3 diagnostics). */
    static String dumpsysDisplay() {
        if (Link.alive()) {
            final Bundle b = Link.shell(Vrr.OP_DISPLAY_DUMP, null, null);
            if (b != null && b.getInt("exit", -1) == 0 && !b.getString("out", "").isEmpty()) return b.getString("out", "");
        }
        if (checkRoot(false)) {
            final String script = "/system/bin/dumpsys display | /system/bin/grep -E 'mActiveModeId|mDefaultModeId|PRIORITY_' || true";
            final R r = su(script, null, 15);
            if (r.ok() && !r.out.isEmpty()) return r.out;
        }
        final R r = exec(Vrr.displayDumpArgv(), null, 15);
        return r.ok() ? r.out : "";
    }

    /**
     * The mode the display is really running now: `cmd display get-active-mode 0` through the helper (adb shell),
     * through su, or directly. A vote or a per-app request only says the system took the request; this is what
     * the panel is actually showing (TouchIdle, heat and app policy can still lower it).
     */
    static Vrr.ActiveMode readActiveMode() {
        String out = "";
        if (Link.alive()) {
            final Bundle b = Link.shell(Vrr.OP_ACTIVE_MODE, null, null);
            if (b != null && b.getInt("exit", -1) == 0) out = b.getString("out", "");
        }
        Vrr.ActiveMode m = Vrr.parseActiveMode(out);
        if (!m.parsed) {
            // v0.0.6 audit: a helper answer that came back but could not be parsed (partial or error text) also
            // falls back to the direct command and then su, instead of keeping "unreadable" while another path works.
            R r = exec(Vrr.activeModeArgv(), null, 10);
            final Vrr.ActiveMode next = Vrr.parseActiveMode(r.ok() ? r.out : "");
            final Vrr.ActiveMode viaRoot;
            if (!next.parsed && checkRoot(false)) {
                r = su("cmd display get-active-mode 0", null, 10);
                viaRoot = Vrr.parseActiveMode(r.ok() ? r.out : "");
            } else {
                viaRoot = next;
            }
            final Vrr.ActiveMode best = viaRoot.parsed ? viaRoot : next;
            if (best.parsed || (m.raw.isEmpty() && !best.raw.isEmpty())) m = best;
        }
        activeMode = m;
        return m;
    }

    private static final String TIMESTATS_DUMP_SCRIPT =
            "/system/bin/dumpsys SurfaceFlinger --timestats -dump -clear 2>/dev/null | /system/bin/grep -m 4 -i displayRefreshRate || true";

    /** SurfaceFlinger timestats (`displayRefreshRate`) through the helper or su (v0.0.4), with the honest reason if not. */
    static Vrr.Timestats readTimestats() {
        String out = "";
        String why = "";
        boolean tried = false;
        if (Link.alive()) {
            tried = true;
            final Bundle b = Link.shell(Vrr.OP_TIMESTATS, null, null);
            if (b != null) {
                if (b.getInt("exit", -1) == 0) out = b.getString("out", "");
                else why = (b.getString("out", "") + " " + b.getString("err", "")).trim();
            }
        }
        if (out.trim().isEmpty() && checkRoot(false)) {
            tried = true;
            final R r = su(TIMESTATS_DUMP_SCRIPT, null, 15);
            if (r.ok() && !r.out.isEmpty()) out = r.out;
            else if (!r.ok()) why = r.text();
        }
        final Vrr.Timestats t = Vrr.parseTimestats(out);
        timestats = t;
        timestatsAt = System.currentTimeMillis();
        // v0.0.6: a long error text from the helper is cleaned and clipped before it reaches the screen and the copy.
        timestatsNote = t.parsed ? "" : !tried ? Lang.s("s_fps_need") : !why.isEmpty() ? Lang.s("s_fps_fail") + Vrr.clip(Vrr.clean(why), 120) : Lang.s("s_fps_off");
        return t;
    }

    private static String argvLine(String[] argv) {
        final StringBuilder cmd = new StringBuilder();
        for (String a : argv) {
            if (cmd.length() > 0) cmd.append(' ');
            cmd.append(Vrr.shQuote(a));
        }
        return cmd.toString();
    }

    /** v0.0.5: turns timestats on/off through the helper (adb shell) or su, or says honestly why it could not. */
    private static Result timestatsToggle(boolean on) {
        // v0.0.7 audit: timestats toggling did not hold the shared busy lock, so it could race diagnose/apply.
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            final String[] argv = on ? Vrr.timestatsEnableArgv() : Vrr.timestatsDisableArgv();
            final String okMessage = Lang.s(on ? "s_fps_started" : "s_fps_stopped");
            String why = "";
            boolean tried = false;
            if (Link.alive()) {
                tried = true;
                final Bundle b = Link.shell(on ? Vrr.OP_TIMESTATS_ENABLE : Vrr.OP_TIMESTATS_DISABLE, null, null);
                if (b != null) {
                    if (b.getInt("exit", -1) == 0) {
                        if (on) timestatsStartedAt = System.currentTimeMillis();
                        return new Result(true, okMessage, false);
                    }
                    why = (b.getString("out", "") + " " + b.getString("err", "")).trim();
                }
            }
            if (checkRoot(false)) {
                tried = true;
                final R r = su(argvLine(argv), null, 10);
                if (r.ok()) {
                    if (on) timestatsStartedAt = System.currentTimeMillis();
                    return new Result(true, okMessage, false);
                }
                why = r.text();
            }
            return new Result(false, !tried ? Lang.s("s_fps_need") : why.isEmpty() ? Lang.s("s_fps_fail") + "dumpsys" : Lang.s("s_fps_fail") + why, false);
        } finally {
            release();
        }
    }

    static Result timestatsEnable() {
        return timestatsToggle(true);
    }

    static Result timestatsDisable() {
        return timestatsToggle(false);
    }

    static String verdictText(int verdict, float activeHz, float maxHz) {
        return Vrr.verdictText(verdict, activeHz, maxHz);
    }

    /**
     * v0.1.2: battery temperature in °C from the sticky battery broadcast (no permission, no receiver kept). Cached for
     * 20 s so the once-a-second Doctor refresh does not keep calling the system. NaN when it cannot be read.
     * v0.1.5: when the helper is connected and has a reading (sysfs, or its `dumpsys battery` fallback), that is the
     * value that actually drives thermal auto-pause, so it is the one shown — together with its source. Otherwise the
     * broadcast reading is used and the source is "broadcast". An unreadable reading has no source.
     * v0.2.9: when the helper's reading expired (its STATUS carries batteryTempStaleKind/batteryTempAgeMs) and the app's
     * own broadcast read fails too, that reason is kept in batteryStaleKind/batteryStaleAgeMs so the diagnostics, the
     * 120Hz page and the unified report can say "갱신 오래됨(5분 초과)" instead of a bare 미확인. A fresh value (helper or
     * broadcast) clears the reason: a fresh reading is shown exactly as cleanly as before.
     */
    static float readBatteryTempC(Context c) {
        try {
            if (c == null) return Float.NaN;
            final long now = android.os.SystemClock.elapsedRealtime();
            // v0.1.2: cache the failure (NaN) too, so an unavailable sensor is not re-queried every second. No lock held
            // around the IPC: a benign duplicate read is better than blocking the main thread behind another thread.
            if (batteryTempAt > 0 && now >= batteryTempAt && now - batteryTempAt < 20_000L)
                return batteryTempC;
            final Bundle st = Link.alive() ? Link.statusCached(null) : null;
            int expireKind = Vrr.BATTERY_AGE_OK;
            long expireAge = -1L;
            if (st != null && st.containsKey("batteryTempC")) {
                final float bt = st.getFloat("batteryTempC", Float.NaN);
                if (!Float.isNaN(bt) && bt >= -40f && bt <= 100f) {
                    batteryTempC = bt;
                    batterySource = Vrr.batterySource(st.getString("batteryTempSource", ""));
                    batteryTempAt = now;
                    batteryStaleKind = Vrr.BATTERY_AGE_OK;
                    batteryStaleAgeMs = -1L;
                    return bt;
                }
                // v0.2.9: remember why the helper's reading is unconfirmed (expired over 5 min, or the clock went back).
                final int k = st.getInt("batteryTempStaleKind", Vrr.BATTERY_AGE_OK);
                if (k == Vrr.BATTERY_AGE_OLD || k == Vrr.BATTERY_AGE_CLOCK) {
                    expireKind = k;
                    expireAge = Math.max(0L, st.getLong("batteryTempAgeMs", -1L));
                }
            }
            final Intent i = c.getApplicationContext().registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            float v = Float.NaN;
            if (i != null) {
                final int t = i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                if (t != Integer.MIN_VALUE) {
                    final float cdeg = t / 10f;
                    if (!Float.isNaN(cdeg) && cdeg >= -40f && cdeg <= 100f) v = cdeg;
                }
            }
            batteryTempC = v;
            batterySource = Float.isNaN(v) ? "" : Vrr.SRC_BROADCAST;
            batteryTempAt = now;
            if (Float.isNaN(v)) {
                batteryStaleKind = expireKind;
                batteryStaleAgeMs = expireKind == Vrr.BATTERY_AGE_OK ? -1L : expireAge;
            } else {
                batteryStaleKind = Vrr.BATTERY_AGE_OK;
                batteryStaleAgeMs = -1L;
            }
            return v;
        } catch (RuntimeException e) {
            return Float.NaN;
        }
    }

    /**
     * v0.3.6: battery level, charging and Android power-saving for the hero status badges. Sticky battery broadcast
     * (no permission) + PowerManager.isPowerSaveMode(), cached for 20 s like the temperature read. An unreadable
     * broadcast is level -1 (unknown, never shown); powerSave is only true when the system really says so.
     */
    static final class BatteryInfo {
        final int level;          // 0..100, -1 when unknown
        final boolean charging;
        final boolean powerSave;

        BatteryInfo(int level, boolean charging, boolean powerSave) {
            this.level = level;
            this.charging = charging;
            this.powerSave = powerSave;
        }
    }

    private static volatile BatteryInfo batteryInfo = new BatteryInfo(-1, false, false);
    private static volatile long batteryInfoAt;

    static BatteryInfo readBatteryInfo(Context c) {
        try {
            if (c == null) return new BatteryInfo(-1, false, false);
            final long now = android.os.SystemClock.elapsedRealtime();
            if (batteryInfoAt > 0 && now >= batteryInfoAt && now - batteryInfoAt < 20_000L) return batteryInfo;
            int level = -1;
            boolean charging = false;
            final Intent i = c.getApplicationContext().registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                final int l = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, Integer.MIN_VALUE);
                final int scale = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, Integer.MIN_VALUE);
                if (l >= 0 && scale > 0 && l <= scale) level = Math.round(l * 100f / scale);
                final int status = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, Integer.MIN_VALUE);
                charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL;
            }
            boolean save = false;
            try {
                final android.os.PowerManager pm = (android.os.PowerManager) c.getApplicationContext().getSystemService(Context.POWER_SERVICE);
                save = pm != null && pm.isPowerSaveMode();
            } catch (RuntimeException ignored) {
            }
            batteryInfo = new BatteryInfo(level, charging, save);
            batteryInfoAt = now;
            return batteryInfo;
        } catch (RuntimeException e) {
            return new BatteryInfo(-1, false, false);
        }
    }

    /**
     * v0.1.4: the thermal auto-pause state for display: the broker's hysteresis state when it is connected (its
     * STATUS bundle carries thermalPaused), otherwise the plain 40 °C threshold from the app's own battery read.
     * Off (false) whenever the toggle is off. Never blocks by itself; the broker is what actually pauses.
     * v0.2.8 audit: only a connected broker's STATUS is live. Link.lastStatus can briefly keep the last bundle of a
     * broker that has gone away (or while the next fetch is pending), and trusting its thermalPaused showed a stale
     * "paused" state on screen. Gate the bundle on Link.alive(); otherwise use the app's own reading on the threshold.
     */
    static boolean thermalPausedNow(Context c, boolean enabled, float batteryTempC) {
        if (!enabled) return false;
        if (Link.alive()) {
            final Bundle st = Link.statusCached(null);
            if (st != null && st.containsKey("thermalPaused")) return st.getBoolean("thermalPaused", false);
        }
        return Vrr.thermalPaused(true, false, batteryTempC);
    }

    /** v0.1.0: the device environment for the one-tap report (never a serial or address). */
    static String deviceEnv() {
        final String e = romEnv;
        if (!e.isEmpty()) return e;
        return Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")";
    }

    // ------------------------------------------------------------------ v0.2.5: GPU / renderer (no new permission)

    /** null = not probed yet, "" = the probe failed (kept so it is not retried on every read). */
    private static volatile String gpuEglRenderer;
    private static volatile Vrr.GpuInfo gpuLast = new Vrr.GpuInfo();

    /**
     * A one-time, light EGL/GLES read of GL_RENDERER, used only when the engine's own Vulkan GPU line is not there yet.
     * Every failure (no EGL, driver refused, anything thrown) stays quietly ""; it needs no permission and is never run
     * on the main thread (the diagnostics call it on its worker).
     */
    private static String probeGpuRenderer() {
        final String known = gpuEglRenderer;
        if (known != null) return known;
        String out = "";
        android.opengl.EGLDisplay dpy = null;
        android.opengl.EGLContext ctx = null;
        android.opengl.EGLSurface srf = null;
        try {
            dpy = android.opengl.EGL14.eglGetDisplay(android.opengl.EGL14.EGL_DEFAULT_DISPLAY);
            if (dpy != null && dpy != android.opengl.EGL14.EGL_NO_DISPLAY) {
                final int[] ver = new int[2];
                if (android.opengl.EGL14.eglInitialize(dpy, ver, 0, ver, 1)) {
                    final int[] cfgAttr = {
                            android.opengl.EGL14.EGL_RENDERABLE_TYPE, android.opengl.EGL14.EGL_OPENGL_ES2_BIT,
                            android.opengl.EGL14.EGL_SURFACE_TYPE, android.opengl.EGL14.EGL_PBUFFER_BIT,
                            android.opengl.EGL14.EGL_NONE};
                    final android.opengl.EGLConfig[] cfg = new android.opengl.EGLConfig[1];
                    final int[] n = new int[1];
                    if (android.opengl.EGL14.eglChooseConfig(dpy, cfgAttr, 0, cfg, 0, 1, n, 0) && n[0] > 0) {
                        final int[] ctxAttr = {android.opengl.EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, android.opengl.EGL14.EGL_NONE};
                        ctx = android.opengl.EGL14.eglCreateContext(dpy, cfg[0], android.opengl.EGL14.EGL_NO_CONTEXT, ctxAttr, 0);
                        final int[] srfAttr = {android.opengl.EGL14.EGL_WIDTH, 1, android.opengl.EGL14.EGL_HEIGHT, 1, android.opengl.EGL14.EGL_NONE};
                        srf = android.opengl.EGL14.eglCreatePbufferSurface(dpy, cfg[0], srfAttr, 0);
                        if (ctx != null && ctx != android.opengl.EGL14.EGL_NO_CONTEXT && srf != null && srf != android.opengl.EGL14.EGL_NO_SURFACE
                                && android.opengl.EGL14.eglMakeCurrent(dpy, srf, srf, ctx)) {
                            out = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {  // no GLES, a refused context, anything: stay quietly unconfirmed
        } finally {
            try {
                if (dpy != null && dpy != android.opengl.EGL14.EGL_NO_DISPLAY) {
                    android.opengl.EGL14.eglMakeCurrent(dpy, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_CONTEXT);
                    if (srf != null && srf != android.opengl.EGL14.EGL_NO_SURFACE) android.opengl.EGL14.eglDestroySurface(dpy, srf);
                    if (ctx != null && ctx != android.opengl.EGL14.EGL_NO_CONTEXT) android.opengl.EGL14.eglDestroyContext(dpy, ctx);
                    android.opengl.EGL14.eglTerminate(dpy);
                }
            } catch (Throwable ignored) {
            }
        }
        final String r = out == null ? "" : out;
        gpuEglRenderer = r;
        return r;
    }

    /** v0.2.5: the GPU / SoC info for the diagnostics and report; background threads only (probes EGL once). */
    static Vrr.GpuInfo gpuInfo(Context c) {
        try {
            final String egl = probeGpuRenderer();
            return gpuFromStatus(egl);
        } catch (RuntimeException | LinkageError e) {
            return rememberGpu(new Vrr.GpuInfo());
        }
    }

    /** v0.2.5: the same info from cached reads only, for the main-thread unified report (never probes EGL). */
    static Vrr.GpuInfo gpuSnapshot() {
        try {
            final String egl = gpuEglRenderer == null ? "" : gpuEglRenderer;
            return gpuFromStatus(egl);
        } catch (RuntimeException | LinkageError e) {
            return gpuLast;
        }
    }

    private static Vrr.GpuInfo gpuFromStatus(String egl) {
        final Bundle st = Link.alive() ? Link.statusCached(null) : null;
        final String engine = st == null ? "" : st.getString("gpu", "");
        return rememberGpu(Vrr.gpuInfo(engine, egl, Build.SOC_MANUFACTURER, Build.SOC_MODEL));
    }

    private static Vrr.GpuInfo rememberGpu(Vrr.GpuInfo g) {
        gpuLast = g;
        return g;
    }

    /**
     * v0.0.5: one measured timestats read — dump & clear, then compare displayed fps with the active mode and
     * the panel maximum. Returns the honest verdict text (or why the read failed) and updates the cached state.
     */
    static Result measureTimestats() {
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            final Vrr.ActiveMode m = readActiveMode();
            final Vrr.Timestats t = readTimestats();
            if (!t.parsed) {
                final String note = timestatsNote.isEmpty() ? Lang.s("s_fps_off") : timestatsNote;
                return new Result(false, note, false);
            }
            final float activeHz = m.parsed ? m.hz : -1f;
            final int verdict = Vrr.fpsVerdict(t.displayRate, activeHz, maxHz);
            final String shown = String.format(java.util.Locale.ROOT, "%.2f fps", t.displayRate);
            final String msg = Lang.f("s_fps_measured", shown, verdictText(verdict, activeHz, maxHz))
                    + " · " + Lang.s("s_actual_short") + ": " + (m.parsed ? m.text() : Lang.s("s_unknown"));
            return new Result(true, msg, false);
        } finally {
            release();
        }
    }

    // ------------------------------------------------------------------ reboot detection (v0.0.5, no permission)

    /** v0.3.8: the kernel boot id never changes while this process lives, so a valid reading is kept (no file read every second). */
    private static volatile String bootIdCache = "";

    /** The kernel boot id, a plain proc file readable without any permission; "" when it cannot be read. */
    static String bootId() {
        final String cached = bootIdCache;
        if (!cached.isEmpty()) return cached;
        try (InputStream in = new java.io.FileInputStream("/proc/sys/kernel/random/boot_id")) {
            final byte[] b = new byte[128];
            final int n = in.read(b);
            if (n > 0) {
                final String s = new String(b, 0, n, StandardCharsets.UTF_8).trim();
                if (Vrr.validBootId(s)) {
                    bootIdCache = s;
                    return s;
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return "";
    }

    /**
     * Compares the boot id (and, as a fallback, the boot wall-clock stamp) with the last app start. No permission is
     * added and no boot receiver is used: the banner is shown in-app when the user opens SmoothOS. Updates the
     * stored boot id/stamp and returns how many saved presets to offer re-applying (0 when nothing should show).
     */
    static int checkReboot(Context c, long nowWall, long nowElapsed, String curBootId) {
        final SharedPreferences p = prefs(c);
        final String prevId = p.getString("bootId", "");
        final long prevStamp = p.getLong("bootStamp", 0);
        final long curStamp = nowWall - nowElapsed;
        final String validCur = Vrr.validBootId(curBootId) ? curBootId : "";
        final boolean did = Vrr.rebooted(prevId, validCur, prevStamp, curStamp);
        // v0.1.6: a detected reboot is a state transition of its own in the recent event timeline.
        // Only when there was a previous boot to compare with (prevId/prevStamp present), not on the very first launch.
        if (did && (!prevId.isEmpty() || prevStamp > 0)) addEvent(c, Vrr.EV_REBOOT, "");
        final int presets = appRates(c).size();
        final boolean optIn = p.getBoolean("rebootNotice", false);
        final String curKey = validCur.isEmpty() ? String.valueOf(curStamp) : validCur;
        final boolean shown = did && optIn && presets > 0 && !curKey.equals(p.getString("rebootNoticeDone", ""));
        p.edit().putString("bootId", validCur).putLong("bootStamp", curStamp).putString("bootKey", curKey).apply();
        rebootBanner = shown;
        rebootPresetCount = presets;
        return shown ? presets : 0;
    }

    /** Hides the reboot banner until the next reboot. */
    static void clearRebootBanner(Context c) {
        rebootBanner = false;
        rebootPresetCount = 0;
        prefs(c).edit().putString("rebootNoticeDone", prefs(c).getString("bootKey", "")).apply();
    }

    // v0.4.2: settings read-source counters this run (diagnostics and the unified report state them honestly).
    private static final Object READ_LOCK = new Object();
    private static final Vrr.ReadCounts READS = new Vrr.ReadCounts();

    private static void noteRead(int kind) {
        synchronized (READ_LOCK) {
            READS.note(kind);
        }
    }

    /** v0.4.2: a copy of the settings read-source counters so far this run. */
    static Vrr.ReadCounts settingReadCounts() {
        synchronized (READ_LOCK) {
            return READS.copy();
        }
    }

    static String readSetting(Context c, String key) {
        final String own = readSettingApp(c, key);
        if (!"?".equals(own)) {
            noteRead(Vrr.READ_SRC_APP);
            return own;
        }
        // v0.4.1: the app's own ContentResolver read failed or was blocked ("?"). Off the main thread and with a live
        // helper, ask `settings get <ns> <key>` through the broker (adb shell rights, no new permission). Never on the
        // main thread: the broker runs a real process and a UI build must not wait on it. Without a broker, or with a
        // refused or unusable answer, the read stays "?" (unknown). v0.4.2: which source answered and whether the
        // fallback worked are counted for the diagnostics one-liner.
        if (Looper.myLooper() == Looper.getMainLooper() || !Link.alive()) {
            noteRead(Vrr.READ_SRC_SKIPPED);
            return own;
        }
        final String v = Vrr.resolveSettingRead(key, own, shellSettingGet(key));
        noteRead("?".equals(v) ? Vrr.READ_SRC_SHELL_FAIL : Vrr.READ_SRC_SHELL_OK);
        return v;
    }

    /**
     * v0.4.2: reads several setting keys — the app's own ContentResolver for every key first and ONE broker call
     * (`settings get` for each missing key in a single batch, OP_SETTINGS_GET_BATCH) only when some key could not be
     * read by the app. Off the main thread and with a live helper only; on the main thread or without a helper a
     * missing key stays "?" (never a process on the UI thread). Every key's source is counted like readSetting.
     * Never null; keys keep their argument order.
     */
    static Map<String, String> readSettings(Context c, String... keys) {
        final LinkedHashMap<String, String> out = new LinkedHashMap<>();
        if (keys == null) return out;
        final java.util.ArrayList<String> missing = new java.util.ArrayList<>();
        for (String k : keys) {
            if (k == null || out.containsKey(k)) continue;
            final String own = readSettingApp(c, k);
            if (!"?".equals(own)) {
                out.put(k, own);
                noteRead(Vrr.READ_SRC_APP);
            } else {
                missing.add(k);
            }
        }
        if (missing.isEmpty()) return out;
        if (Looper.myLooper() == Looper.getMainLooper() || !Link.alive()) {
            for (String k : missing) {
                out.put(k, "?");
                noteRead(Vrr.READ_SRC_SKIPPED);
            }
            return out;
        }
        final String spec = Vrr.settingsBatchSpec(missing.toArray(new String[0]));
        final Map<String, String> got = spec == null ? null : shellSettingGets(spec);
        for (String k : missing) {
            final String raw = got == null ? null : got.get(k);
            final String v = Vrr.resolveSettingRead(k, "?", raw == null ? "" : raw);
            out.put(k, v);
            noteRead("?".equals(v) ? Vrr.READ_SRC_SHELL_FAIL : Vrr.READ_SRC_SHELL_OK);
        }
        return out;
    }

    /** The app's own Settings read (ContentResolver): the value, "null" when unset, or "?" when it could not be read. */
    private static String readSettingApp(Context c, String key) {
        try {
            final String ns = Vrr.namespaceOf(key);
            // v0.0.7 audit: an unknown key used to fall through to the system namespace.
            if (ns.isEmpty()) return "?";
            final String v;
            if (ns.equals("global")) v = Settings.Global.getString(c.getContentResolver(), key);
            else if (ns.equals("secure")) v = Settings.Secure.getString(c.getContentResolver(), key);
            else v = Settings.System.getString(c.getContentResolver(), key);
            return v == null ? "null" : v;
        } catch (RuntimeException e) {
            return "?";
        }
    }

    /** v0.4.1: `settings get` through the helper (validated argv in Broker); "" when the helper is gone or the call fails. */
    private static String shellSettingGet(String key) {
        final Bundle b = Link.shell(Vrr.OP_SETTINGS_GET, key, null);
        if (b == null || b.getInt("exit", -1) != 0) return "";
        final String out = b.getString("out", "");
        return out == null ? "" : out;
    }

    /** v0.4.2: batched `settings get` through the helper (validated spec in Broker); null when the call fails. */
    private static Map<String, String> shellSettingGets(String spec) {
        final Bundle b = Link.shell(Vrr.OP_SETTINGS_GET_BATCH, spec, null);
        if (b == null || b.getInt("exit", -1) != 0) return null;
        final String out = b.getString("out", "");
        return Vrr.parseSettingBatch(out == null ? "" : out);
    }

    static String prop(String k) {
        final R r = exec(new String[]{"/system/bin/getprop", k}, null, 5);
        return r.ok() ? r.out.trim() : "";
    }

    // ------------------------------------------------------------------ TouchIdle unlock (su)

    static final String APPLY_SCRIPT = "set -e\n"
            + "D=" + Vrr.DIR + "\n"
            + "DST=" + Vrr.DST + "\n"
            + "NS=/system/bin/nsenter; [ -x \"$NS\" ] || NS=nsenter\n"
            + "mkdir -p \"$D\"; chmod 755 \"$D\"\n"
            + "if ! \"$NS\" -t 1 -m mount 2>/dev/null | grep -qF \" $DST \"; then cp -f \"$DST\" \"$D/oplus_vrr_config.original.json\"; fi\n"
            + "cat > \"$D/oplus_vrr_config.smoothos.json\"\n"
            + "chmod 644 \"$D/oplus_vrr_config.smoothos.json\"\n"
            + "chown root:root \"$D/oplus_vrr_config.smoothos.json\" 2>/dev/null || true\n"
            + "chcon u:object_r:system_file:s0 \"$D/oplus_vrr_config.smoothos.json\" 2>/dev/null || true\n"
            + "if \"$NS\" -t 1 -m mount 2>/dev/null | grep -qF \" $DST \"; then\n"
            + "  \"$NS\" -t 1 -m umount \"$DST\" 2>/dev/null || \"$NS\" -t 1 -m umount -l \"$DST\" || true\n"
            + "fi\n"
            + "\"$NS\" -t 1 -m mount --bind \"$D/oplus_vrr_config.smoothos.json\" \"$DST\"\n"
            + "\"$NS\" -t 1 -m mount 2>/dev/null | grep -F \" $DST \"\n";

    static final String RESTORE_SCRIPT = "NS=/system/bin/nsenter; [ -x \"$NS\" ] || NS=nsenter\n"
            + "DST=" + Vrr.DST + "\n"
            + "if \"$NS\" -t 1 -m mount 2>/dev/null | grep -qF \" $DST \"; then\n"
            + "  \"$NS\" -t 1 -m umount \"$DST\" 2>/dev/null || \"$NS\" -t 1 -m umount -l \"$DST\" || true\n"
            + "  echo UNMOUNTED\n"
            + "else echo NOT_MOUNTED; fi\n"
            + "\"$NS\" -t 1 -m mount 2>/dev/null | grep -F \" $DST \" || true\n";

    /** Result of an action: {ok, message}. Run off the main thread. */
    static final class Result {
        final boolean ok;
        final String message;
        final boolean keysMissing;

        Result(boolean ok, String message, boolean keysMissing) {
            this.ok = ok;
            this.message = message;
            this.keysMissing = keysMissing;
        }
    }

    /** Validates and patches the live stock file, bind-mounts it, verifies the read-back, then soft reboots. */
    static Result apply(Context c) {
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            if (!checkRoot(true)) return new Result(false, Lang.s("s_root_missing"), false);
            final boolean wasMounted = isMounted();
            final String original = readOriginal(wasMounted);
            if (original.isEmpty()) return new Result(false, Lang.s("s_apply_no_config"), false);
            final Vrr.Patch p = Vrr.patch(original);
            keys = Vrr.inspect(original);
            if (!p.ok) {
                if (!p.missing.isEmpty()) return new Result(false, Lang.s("s_keys_missing") + String.join(", ", p.missing), true);
                return new Result(false, Lang.f("s_apply_bad_patch", p.error), false);
            }
            final R r = su(APPLY_SCRIPT, p.json, 30);
            if (!r.ok()) return new Result(false, Lang.f("s_apply_mount_failed", r.text()), false);
            final String back = readVisible();
            final Vrr.Patch check = Vrr.inspect(back);
            if (!check.ok || !check.missing.isEmpty()) return new Result(false, Lang.s("s_apply_readback_failed"), false);
            for (String k : Vrr.PATCH_KEYS) {
                if (!"false".equals(check.values.get(k))) return new Result(false, Lang.f("s_apply_not_applied", k), false);
            }
            mounted = true;
            visibleJson = back;
            keys = check;
            final R reboot = su("setprop ctl.restart zygote", null, 8);
            lastActionAt = System.currentTimeMillis();
            if (!reboot.ok()) return new Result(true, Lang.s("s_apply_ok") + " (" + Lang.s("s_reboot_bad") + reboot.text() + ")", false);
            return new Result(true, Lang.s("s_apply_ok"), false);
        } finally {
            release();
        }
    }

    /** Unmounts the bind mount in PID 1's namespace, verifies it is gone, then soft reboots. */
    static Result restore(Context c) {
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            if (!checkRoot(true)) return new Result(false, Lang.s("s_root_missing"), false);
            final R r = su(RESTORE_SCRIPT, null, 20);
            if (r.err.contains("permission denied") || r.err.contains("not found")) return new Result(false, Lang.s("s_restore_bad") + r.text(), false);
            final boolean still = isMounted();
            if (still) return new Result(false, Lang.s("s_restore_bad") + r.text(), false);
            final R reboot = su("setprop ctl.restart zygote", null, 8);
            lastActionAt = System.currentTimeMillis();
            if (!reboot.ok()) return new Result(true, Lang.s("s_restore_ok") + " (" + Lang.s("s_reboot_bad") + reboot.text() + ")", false);
            return new Result(true, Lang.s("s_restore_ok"), false);
        } finally {
            release();
        }
    }

    static Result softReboot() {
        // v0.0.7 audit: hold the shared busy lock like every other ColorOS action.
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            if (!checkRoot(false)) return new Result(false, Lang.s("s_root_missing"), false);
            final R r = su("setprop ctl.restart zygote", null, 8);
            return r.ok() ? new Result(true, Lang.s("s_reboot_ok"), false) : new Result(false, Lang.s("s_reboot_bad") + r.text(), false);
        } finally {
            release();
        }
    }

    // ------------------------------------------------------------------ refresh-rate defence (works without root)

    static Result vote(Context c, boolean on) {
        // v0.0.7 audit: vote did not hold the shared busy lock; the tile and the app could overlap diagnose/apply.
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            String why = "";
            if (Link.alive()) {
                final Bundle b = Link.shell(on ? Vrr.OP_VOTE_ON : Vrr.OP_VOTE_OFF, null, null);
                if (b != null) {
                    final int exit = b.getInt("exit", -1);
                    if (exit == 0) {
                        final Result r = recordVote(c, on, Vrr.serviceResult(b.getString("out", "")));
                        if (r.ok) {
                            noteVote();
                            if (on) Link.resetBackoff();  // v0.1.0: a manual 120 Hz vote clears the re-vote back-off
                        }
                        return r;
                    }
                    why = b.getString("out", "") + " " + b.getString("err", "");
                }
            }
            if (checkRoot(false)) {
                final R r = su(on ? Vrr.VOTE_ON : Vrr.VOTE_OFF, null, 10);
                if (r.ok()) {
                    final Result done = recordVote(c, on, Vrr.serviceResult(r.out));
                    if (done.ok) {
                        noteVote();
                        if (on) Link.resetBackoff();  // v0.1.0: a manual 120 Hz vote clears the re-vote back-off
                    }
                    return done;
                }
                why = r.text();
            }
            return new Result(false, why.trim().isEmpty() ? Lang.s("s_vote_need") : Lang.s("s_vote_bad") + why.trim(), false);
        } finally {
            release();
        }
    }

    /** Remembers the last successful vote for the Quick Settings tile and advises the tile to redraw. */
    private static Result recordVote(Context c, boolean on, Boolean accepted) {
        final Result r = voteResult(on, accepted);
        if (r.ok) {
            prefs(c).edit().putBoolean("voteOn", on).apply();
            addEvent(c, on ? Vrr.EV_VOTE_ON : Vrr.EV_VOTE_OFF, "");  // v0.1.6 event timeline
            requestTile(c);
        }
        return r;
    }

    /** The last 120 Hz vote this app sent successfully (a vote is not a lock: TouchIdle/heat can still lower it). */
    static boolean voteOn(Context c) {
        return prefs(c).getBoolean("voteOn", false);
    }

    private static void requestTile(Context c) {
        try {
            final android.content.ComponentName cn = new android.content.ComponentName(c, SmoothOsTileService.class);
            c.getMainExecutor().execute(() -> {
                try {
                    android.service.quicksettings.TileService.requestListeningState(c, cn);
                } catch (RuntimeException ignored) {
                    // no quick settings service on this device: the tile simply stays as it was
                }
            });
        } catch (RuntimeException ignored) {
            // never let a tile refresh break the vote result
        }
    }

    /** Says whether the system took the vote (the boolean `service call` returned) and what mode the display really uses now. */
    private static Result voteResult(boolean on, Boolean accepted) {
        final Vrr.ActiveMode m = readActiveMode();
        final StringBuilder b = new StringBuilder(Lang.s(on ? "s_vote_sent" : "s_vote_cleared"));
        if (accepted != null) b.append(' ').append(accepted ? Lang.s("s_request_accepted") : Lang.s("s_request_rejected"));
        b.append(" · ").append(Lang.s("s_actual_short")).append(": ").append(m.parsed ? m.text() : Lang.s("s_unknown"));
        return new Result(!Boolean.FALSE.equals(accepted), b.toString(), false);
    }

    // ------------------------------------------------------------------ per-app refresh rate (no root, ColorOS 17)

    private static final String PREF_APP_RATE = "appRate.";
    /** v0.3.6: the boot key (`bootKey`, written by checkReboot) when a saved preset was applied, for the hero badge. */
    private static final String PREF_APP_RATE_BOOT = "appRateBoot.";

    /** What was last asked for each package (reference only: the system keeps it in memory and a reboot clears it).
     *  This list is also the saved preset that the one-tap re-apply button sends again; it is sorted by package. */
    static Map<String, Integer> appRates(Context c) {
        final java.util.TreeMap<String, Integer> out = new java.util.TreeMap<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getKey() == null || !e.getKey().startsWith(PREF_APP_RATE)) continue;
            final String pkg = e.getKey().substring(PREF_APP_RATE.length());
            if (!(e.getValue() instanceof Integer)) continue;
            final int id = (Integer) e.getValue();
            if (!Vrr.validPreset(pkg, id)) continue;
            out.put(pkg, id);
        }
        return out;
    }

    /**
     * v0.3.6: how many saved per-app presets were applied in another boot (ColorOS loses per-app rates on a reboot)
     * and therefore have to be sent again. A preset with no recorded boot key (unknown) is not counted.
     */
    static int presetsNeedReapply(Context c) {
        if (c == null) return 0;
        final SharedPreferences p = prefs(c);
        final String cur = bootKeyNow(c);
        if (cur.isEmpty()) return 0;
        // v0.3.8: one pass over the cached preferences (Vrr.presetsNeedReapply) instead of building the sorted
        // appRates map and looking up every boot key separately on each one-second refresh.
        return Vrr.presetsNeedReapply(p.getAll(), cur);
    }

    /**
     * v0.3.6: the boot key the re-apply badge compares — the kernel boot id when it is readable (same string
     * checkReboot stores as bootKey), otherwise the bootKey saved at app start. Read on the main thread from the
     * cached prefs, with no stale window before checkReboot finishes after a reboot.
     */
    private static String bootKeyNow(Context c) {
        final String id = bootId();
        if (Vrr.validBootId(id)) return id;
        final String stored = prefs(c).getString("bootKey", "");
        return stored == null ? "" : stored;
    }

    private static final class Sent {
        boolean sent;      // the service call ran
        Boolean accepted;  // Parcel return value: TRUE accepted, FALSE refused, null unreadable
        String why = "";
    }

    /** Sends one per-app rate request without touching the saved presets; returns what the Parcel said. */
    private static Sent callAppRate(Context c, String pkg, int rateId) {
        final Sent s = new Sent();
        if (!Vrr.validPackage(pkg)) {
            s.why = Lang.s("s_invalid_package") + pkg;
            return s;
        }
        if (!Vrr.validRateId(rateId)) {
            s.why = Lang.s("s_app_rate_bad") + rateId;
            return s;
        }
        String why = "";
        if (Link.alive()) {
            final Bundle b = Link.shell(Vrr.OP_APP_RATE, pkg, String.valueOf(rateId));
            if (b != null) {
                if (b.getInt("exit", -1) == 0) {
                    s.sent = true;
                    s.accepted = Vrr.serviceResult(b.getString("out", ""));
                    return s;
                }
                why = b.getString("out", "") + " " + b.getString("err", "");
            }
        }
        if (checkRoot(false)) {
            final String[] argv = Vrr.perAppArgv(pkg, rateId);
            if (argv != null) {
                final StringBuilder cmd = new StringBuilder();
                for (String a : argv) {
                    if (cmd.length() > 0) cmd.append(' ');
                    cmd.append(Vrr.shQuote(a));
                }
                final R r = su(cmd.toString(), null, 10);
                if (r.ok()) {
                    s.sent = true;
                    s.accepted = Vrr.serviceResult(r.out);
                    return s;
                }
                why = r.text();
            }
        }
        s.why = why.trim().isEmpty() ? Lang.s("s_vote_need") : Lang.s("s_app_rate_bad") + why.trim();
        return s;
    }

    /**
     * Sends `service call oplusscreenmode 12 s16 &#60;pkg&#62; i32 &#60;rateId&#62;` (rateId 0 releases) through the helper
     * or su, then reads `cmd display get-active-mode 0` to say what the display is really running.
     */
    static Result appRate(Context c, String pkg, int rateId) {
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        try {
            return appRateLocked(c, pkg, rateId);
        } finally {
            release();
        }
    }

    private static Result appRateLocked(Context c, String pkg, int rateId) {
        if (!Vrr.validPackage(pkg)) return new Result(false, Lang.s("s_invalid_package") + pkg, false);
        if (!Vrr.validRateId(rateId)) return new Result(false, Lang.s("s_app_rate_bad") + rateId, false);
        final Sent s = callAppRate(c, pkg, rateId);
        if (!s.sent) return new Result(false, s.why, false);
        return appRateResult(c, pkg, rateId, s.accepted);
    }

    /** Adds one package line to the result text, at most 20 details so the message stays readable. */
    private static void badLine(StringBuilder b, int[] n, String pkg, String why) {
        if (n[0]++ >= 20) return;
        b.append('\n').append(pkg).append(": ").append(why);
        if (n[0] == 20) b.append("\n…");
    }

    /**
     * v0.0.4: sends every saved per-app preset again. ColorOS keeps per-app requests in memory and loses them on a
     * reboot, so this is the one-tap way back. Each package's Parcel return value is counted honestly (accepted,
     * refused, unreadable, failed); a refused re-apply never deletes the saved preset. When the global 120 Hz vote
     * is on, the result repeats the known interference warning.
     */
    static Result reapplyPresets(Context c) {
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            final Map<String, Integer> saved = appRates(c);
            if (saved.isEmpty()) return new Result(false, Lang.s("s_preset_none"), false);
            int ok = 0, rejected = 0, unknown = 0, failed = 0;
            final StringBuilder bad = new StringBuilder();
            final int[] lines = {0};
            final java.util.List<String> applied = new java.util.ArrayList<>();
            for (Map.Entry<String, Integer> e : saved.entrySet()) {
                final String pkg = e.getKey();
                final int id = e.getValue();
                final Sent r = callAppRate(c, pkg, id);
                if (!r.sent) {
                    ++failed;
                    badLine(bad, lines, pkg, r.why);
                } else if (Boolean.TRUE.equals(r.accepted)) {
                    ++ok;
                    applied.add(pkg);
                } else if (Boolean.FALSE.equals(r.accepted)) {
                    ++rejected;
                    badLine(bad, lines, pkg, Lang.s("s_request_rejected"));
                } else {
                    ++unknown;
                    applied.add(pkg);
                }
            }
            // v0.3.6: remember this boot for the presets that were sent (accepted or unreadable), so the hero badge
            // only says a re-apply is needed after a real reboot; a refused / failed request keeps its old key.
            final String bootNow = bootKeyNow(c);
            if (!bootNow.isEmpty() && !applied.isEmpty()) {
                final SharedPreferences.Editor be = prefs(c).edit();
                for (String pkg : applied) be.putString(PREF_APP_RATE_BOOT + pkg, bootNow);
                be.apply();
            }
            final Vrr.ActiveMode m = readActiveMode();
            final StringBuilder msg = new StringBuilder(Lang.f("s_preset_reapplied", saved.size(), ok, rejected, unknown, failed));
            if (bad.length() > 0) msg.append(bad);
            msg.append(" · ").append(Lang.s("s_actual_short")).append(": ").append(m.parsed ? m.text() : Lang.s("s_unknown"));
            if (voteOn(c)) msg.append('\n').append(Lang.s("s_app_vote_blocks"));
            return new Result(ok + unknown > 0 && rejected == 0 && failed == 0, msg.toString(), false);
        } finally {
            release();
        }
    }

    private static Result appRateResult(Context c, String pkg, int rateId, Boolean accepted) {
        if (accepted == null || accepted) {  // a refused request is not kept as an assignment
            if (rateId == Vrr.RATE_OFF) prefs(c).edit().remove(PREF_APP_RATE + pkg).remove(PREF_APP_RATE_BOOT + pkg).apply();
            else {
                final SharedPreferences.Editor e = prefs(c).edit().putInt(PREF_APP_RATE + pkg, rateId);
                // v0.3.6: record the boot this preset was sent in (unknown boot key -> no recorded key, never guessed)
                final String bootNow = bootKeyNow(c);
                if (!bootNow.isEmpty()) e.putString(PREF_APP_RATE_BOOT + pkg, bootNow);
                else e.remove(PREF_APP_RATE_BOOT + pkg);
                e.apply();
            }
        }
        final Vrr.ActiveMode m = readActiveMode();
        final String target = rateId == Vrr.RATE_OFF ? Lang.s("s_app_rate_off") : Vrr.rateHz(rateId) + "Hz";
        final StringBuilder b = new StringBuilder(Lang.f("s_app_rate_sent", pkg, target));
        if (accepted != null) b.append(' ').append(accepted ? Lang.s("s_request_accepted") : Lang.s("s_request_rejected"));
        b.append(" · ").append(Lang.s("s_actual_short")).append(": ").append(m.parsed ? m.text() : Lang.s("s_unknown"));
        return new Result(!Boolean.FALSE.equals(accepted), b.toString(), false);
    }

    /** Applies one rate to several packages, then reports the actual active mode once. Holds the busy lock once. */
    static Result appRates(Context c, java.util.Collection<String> pkgs, int rateId) {
        if (pkgs == null || pkgs.isEmpty()) return new Result(false, Lang.s("s_app_no_target"), false);  // v0.1.2 audit: null collection
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        try {
            int ok = 0;
            final StringBuilder bad = new StringBuilder();
            final int[] lines = {0};
            for (String pkg : pkgs) {
                if (pkg == null) continue;
                final Result r = appRateLocked(c, pkg, rateId);
                if (r.ok) ++ok;
                else badLine(bad, lines, pkg, r.message);
            }
            final Vrr.ActiveMode m = readActiveMode();
            final String summary = rateId == Vrr.RATE_OFF ? Lang.f("s_app_cleared", ok) : Lang.f("s_app_applied", ok, Vrr.rateHz(rateId) + "Hz");
            final String msg = summary + (bad.length() > 0 ? "\n" + Lang.s("s_app_rate_bad") + bad : "")
                    + " · " + Lang.s("s_actual_short") + ": " + (m.parsed ? m.text() : Lang.s("s_unknown"));
            return new Result(ok > 0 && bad.length() == 0, msg, false);
        } finally {
            release();
        }
    }

    private static synchronized void noteVote() {
        final long now = System.currentTimeMillis();
        if (voteWindowStart == 0 || now - voteWindowStart > Vrr.VOTE_WINDOW_MS) {
            voteWindowStart = now;
            votesInWindow = 0;
        }
        ++votesInWindow;
        lastVoteAt = now;
    }

    static volatile long lastVoteAt, voteWindowStart;
    static volatile int votesInWindow;

    /** Writes one validated setting through the helper (no root) or su. Returns "" or an error. */
    static String putSetting(Context c, String key, String value, boolean restore) {
        if (restore ? !Vrr.validStoredValue(key, value) : !Vrr.validSettingValue(key, value)) return Lang.s("s_invalid_value") + key;
        String why = "";
        if (Link.alive()) {
            final Bundle b = Link.shell(restore ? Vrr.OP_SETTINGS_RESTORE : Vrr.OP_SETTINGS_PUT, key, value);
            if (b != null && b.getInt("exit", -1) == 0) return "";
            if (b != null) why = Lang.s("s_vote_bad") + b.getString("err", "") + " " + b.getString("out", "");
        }
        if (checkRoot(false)) {
            final String[] argv = restore ? Vrr.settingsRestoreArgv(key, value) : Vrr.settingsPutArgv(key, value);
            if (argv == null) return Lang.s("s_invalid_value") + key;
            final StringBuilder cmd = new StringBuilder();
            for (String a : argv) {
                if (cmd.length() > 0) cmd.append(' ');
                cmd.append(Vrr.shQuote(a));
            }
            final R r = su(cmd.toString(), null, 10);
            if (r.ok()) return "";
            return Lang.s("s_vote_bad") + r.text();
        }
        return !why.isEmpty() ? why : Lang.s("s_vote_need");
    }

    /** Applies the five values after saving the device's originals once. `values` holds validated strings. */
    static Result applySettings(Context c, Map<String, String> values) {
        // v0.0.7 audit: hold the shared busy lock so a settings write cannot overlap diagnose/apply.
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            return applySettingsLocked(c, values);
        } finally {
            release();
        }
    }

    private static Result applySettingsLocked(Context c, Map<String, String> values) {
        if (values == null) return new Result(false, Lang.s("s_invalid_value"), false);  // v0.1.2 audit: null map
        final SharedPreferences p = prefs(c);
        final SharedPreferences.Editor save = p.edit();
        // v0.4.2: validate every value first (same message as before), then read all keys this apply touches in one
        // batched read — the before values and any original still missing — instead of one helper call per key.
        for (Map.Entry<String, String> e : values.entrySet()) {
            final String k = e.getKey();
            if (!Vrr.validSettingValue(k, e.getValue())) return new Result(false, Lang.s("s_invalid_value") + k + " = " + e.getValue(), false);
        }
        final Map<String, String> beforeMap = readSettings(c, values.keySet().toArray(new String[0]));
        for (Map.Entry<String, String> e : values.entrySet()) {
            final String k = e.getKey();
            if (!p.contains(PREF_ORIG + k)) {
                final String orig = beforeMap.get(k);
                // v0.0.6 audit: "?" (settings read failed) is not an original value; saving it made every later restore fail.
                if (orig == null || "?".equals(orig)) return new Result(false, Lang.s("s_invalid_value") + k, false);
                save.putString(PREF_ORIG + k, orig);
            }
        }
        save.apply(); // originals exist before anything is written
        // v0.4.0: one batch shares a time stamp. Each write leaves a history entry (what was written, what the
        // device held right before — read above in one batched read — when and how it ended) for the one-tap undo.
        final long batchAt = System.currentTimeMillis();
        for (Map.Entry<String, String> e : values.entrySet()) {
            final String k = e.getKey();
            final String before = beforeMap.get(k);
            final String why = putSetting(c, k, e.getValue(), false);
            noteSettingChange(c, Vrr.settingChange(batchAt, k, e.getValue(), before, Vrr.SET_OP_APPLY, why.isEmpty(), why));
            if (!why.isEmpty()) return new Result(false, why, false);
            prefs(c).edit().putString(PREF_VAL + k, e.getValue()).apply();
        }
        final Vrr.ActiveMode m = readActiveMode();
        return new Result(true, Lang.s("s_values_applied") + " · " + Lang.s("s_actual_short") + ": " + (m.parsed ? m.text() : Lang.s("s_unknown")), false);
    }

    static Result restoreSettings(Context c) {
        return restoreSettings(c, Vrr.SETTING_KEYS);
    }

    static Result restoreSettings(Context c, String... keys) {
        // v0.0.7 audit: hold the shared busy lock while restoring system settings.
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            return restoreSettingsLocked(c, keys);
        } finally {
            release();
        }
    }

    private static Result restoreSettingsLocked(Context c, String... keys) {
        if (keys == null) return new Result(false, Lang.s("s_values_noorig"), false);  // v0.1.3 audit: null keys
        final SharedPreferences p = prefs(c);
        boolean any = false;
        final StringBuilder bad = new StringBuilder();
        final long batchAt = System.currentTimeMillis();  // v0.4.0: one restore press is one undo batch
        // v0.4.2: read the values held before the restore for every key of this press in one batched read.
        final java.util.ArrayList<String> restoring = new java.util.ArrayList<>();
        for (String k : keys) {
            if (k == null || p.getString(PREF_ORIG + k, null) == null) continue;
            any = true;
            restoring.add(k);
        }
        final Map<String, String> beforeMap = readSettings(c, restoring.toArray(new String[0]));
        for (String k : restoring) {
            final String orig = p.getString(PREF_ORIG + k, null);
            final String before = beforeMap.get(k);
            final String why = putSetting(c, k, orig, true);
            noteSettingChange(c, Vrr.settingChange(batchAt, k, orig, before, Vrr.SET_OP_RESTORE, why.isEmpty(), why));
            if (!why.isEmpty()) bad.append("\n").append(k).append(": ").append(why);
            else p.edit().remove(PREF_VAL + k).apply();
        }
        if (!any) return new Result(false, Lang.s("s_values_noorig"), false);
        if (bad.length() == 0) readActiveMode();
        return new Result(bad.length() == 0, bad.length() == 0 ? Lang.s("s_values_restored") : Lang.s("s_vote_bad") + bad, false);
    }

    // ------------------------------------------------------------------ v0.4.0: settings apply history & one-tap undo

    private static final String PREF_SETTING_LOG = "settingLog";
    /** v0.4.1: the read-modify-write of the history (a write, a clear from the [이력 비우기] button) takes this one lock. */
    private static final Object SETLOG_LOCK = new Object();

    /** v0.4.0: the saved settings write history (oldest first; at most Vrr.SETTING_LOG_MAX). Never throws. */
    static java.util.List<Vrr.SettingChange> settingLog(Context c) {
        if (c == null) return new java.util.ArrayList<>();
        return Vrr.parseSettingChanges(prefs(c).getString(PREF_SETTING_LOG, ""));
    }

    private static void noteSettingChange(Context c, Vrr.SettingChange e) {
        if (c == null || e == null) return;
        synchronized (SETLOG_LOCK) {
            final java.util.List<Vrr.SettingChange> log = new java.util.ArrayList<>(settingLog(c));
            Vrr.appendSettingChange(log, e);
            prefs(c).edit().putString(PREF_SETTING_LOG, Vrr.exportSettingChanges(log)).apply();
        }
    }

    /**
     * v0.4.1: forgets only the settings apply history (settingLog) and returns how many entries were removed. Saved
     * originals (vrrOrig_*), applied values (vrr_*), per-app presets, the 120 Hz vote, check history and the event
     * timeline stay as they are.
     */
    static int clearSettingLog(Context c) {
        if (c == null) return 0;
        synchronized (SETLOG_LOCK) {
            final int n = settingLog(c).size();
            prefs(c).edit().remove(PREF_SETTING_LOG).apply();
            return n;
        }
    }

    /**
     * v0.4.0: one-tap undo — for every undoable entry of the newest batch (Vrr.undoIndices: the last Apply, Restore or
     * Undo press that changed something) writes its previous value back, or deletes the setting when the device had
     * none ("null"), through the same validated write as a restore. Every write is logged as an undo entry, so the
     * undo itself can be undone. A write that fails names the key and the reason in the result message.
     */
    static Result undoLastSettings(Context c) {
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            final SharedPreferences p = prefs(c);
            final java.util.List<Vrr.SettingChange> log = settingLog(c);
            final int[] idx = Vrr.undoIndices(log);
            if (idx.length == 0) return new Result(false, Lang.s("s_setlog_none_undo"), false);
            final long batchAt = System.currentTimeMillis();
            int done = 0;
            final StringBuilder okList = new StringBuilder();
            final StringBuilder bad = new StringBuilder();
            // v0.4.2: one batched read of the values held before each undo write (a repeated key is read again below).
            final java.util.ArrayList<String> targetKeys = new java.util.ArrayList<>();
            for (int i : idx) {
                final String target = Vrr.undoTarget(log.get(i));
                if (target != null) targetKeys.add(log.get(i).key);
            }
            final Map<String, String> beforeMap = readSettings(c, targetKeys.toArray(new String[0]));
            final java.util.HashSet<String> written = new java.util.HashSet<>();
            for (int i : idx) {
                final Vrr.SettingChange e = log.get(i);
                final String target = Vrr.undoTarget(e);
                if (target == null) continue;
                final String before = written.add(e.key) ? beforeMap.get(e.key) : readSetting(c, e.key);
                final String why = putSetting(c, e.key, target, true);
                noteSettingChange(c, Vrr.settingChange(batchAt, e.key, target, before, Vrr.SET_OP_UNDO, why.isEmpty(), why));
                if (!why.isEmpty()) {
                    bad.append("\n").append(e.key).append(": ").append(why);
                    continue;
                }
                ++done;
                if (okList.length() > 0) okList.append(", ");
                okList.append(e.key).append("=").append(target);
                if ("null".equals(target)) p.edit().remove(PREF_VAL + e.key).apply();
                else p.edit().putString(PREF_VAL + e.key, target).apply();
            }
            if (done > 0) readActiveMode();
            final String okMsg = done > 0 ? Lang.f("s_setlog_undone", done, okList.toString()) : "";
            final String badMsg = bad.length() == 0 ? "" : Lang.f("s_setlog_undo_failed", bad.toString().trim());
            if (badMsg.isEmpty()) return new Result(true, okMsg, false);
            return new Result(false, okMsg.isEmpty() ? badMsg : okMsg + "\n" + badMsg, false);
        } finally {
            release();
        }
    }

    /**
     * Kangmori/Hz120Switch's highest-tier special value: peak_refresh_rate=1 and min_refresh_rate=1 (some
     * ColorOS 16/17 models take 1 as "the top rate"). The originals are saved through applySettings before
     * anything is written; turning it off restores just those two. The actual active mode is read afterwards.
     */
    static Result applyPeakOne(Context c, boolean on) {
        // v0.0.7 audit: hold the shared busy lock (applySettingsLocked/restoreSettingsLocked do not re-acquire).
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            final SharedPreferences p = prefs(c);
            final Vrr.ActiveMode m;
            if (on) {
                final Map<String, String> vals = new LinkedHashMap<>();
                vals.put(Vrr.K_PEAK, "1");
                vals.put(Vrr.K_MIN, "1");
                final Result r = applySettingsLocked(c, vals);
                if (!r.ok) return r;
                p.edit().putBoolean("peakOne", true).apply();
                return r;
            }
            final boolean saved = p.contains(PREF_ORIG + Vrr.K_PEAK) || p.contains(PREF_ORIG + Vrr.K_MIN);
            Result r;
            if (saved) {
                r = restoreSettingsLocked(c, Vrr.K_PEAK, Vrr.K_MIN);
            } else {
                final Map<String, String> vals = new LinkedHashMap<>();
                vals.put(Vrr.K_PEAK, "0");
                vals.put(Vrr.K_MIN, "0");
                r = applySettingsLocked(c, vals);
            }
            // v0.0.6 audit: the switch only reads as off when the restore (or reset) really worked.
            if (r.ok) p.edit().putBoolean("peakOne", false).apply();
            m = readActiveMode();
            return new Result(r.ok, r.message + " · " + Lang.s("s_actual_short") + ": " + (m.parsed ? m.text() : Lang.s("s_unknown")), false);
        } finally {
            release();
        }
    }

    /**
     * v0.0.6: forgets every saved per-app preset. Only appRate.* is removed; the global 120 Hz vote, automatic
     * re-vote, refresh-rate settings, theme and language stay as they are. Returns how many valid presets were cleared.
     */
    static int clearPresets(Context c) {
        if (c == null) return 0;  // v0.1.8 audit: same null guard as clearPresets(c, packages)/clearEvents/clearHistory
        final SharedPreferences p = prefs(c);
        final Map<String, ?> all = p.getAll();
        final SharedPreferences.Editor e = p.edit();
        int n = 0;
        for (Map.Entry<String, ?> x : all.entrySet()) {
            final String key = x.getKey();
            if (key == null) continue;
            if (key.startsWith(PREF_APP_RATE_BOOT)) {
                e.remove(key);  // v0.3.6: the boot key of a preset that is going
                continue;
            }
            if (!key.startsWith(PREF_APP_RATE)) continue;
            final String pkg = key.substring(PREF_APP_RATE.length());
            if (x.getValue() instanceof Integer && Vrr.validPreset(pkg, (Integer) x.getValue())) ++n;
            e.remove(key);
        }
        e.apply();
        return n;
    }

    /**
     * v0.1.3: forgets only the appRate.* presets of the given packages (the uninstalled apps the user confirmed).
     * Installed app presets, the global 120 Hz vote, settings, theme and language stay as they are.
     */
    static int clearPresets(Context c, java.util.Collection<String> packages) {
        if (c == null || packages == null || packages.isEmpty()) return 0;
        final SharedPreferences p = prefs(c);
        final Map<String, ?> all = p.getAll();
        final SharedPreferences.Editor e = p.edit();
        int n = 0;
        for (String pkg : packages) {
            if (pkg == null || !Vrr.validPackage(pkg)) continue;
            final String key = PREF_APP_RATE + pkg;
            if (!all.containsKey(key)) continue;
            final Object v = all.get(key);
            if (v instanceof Integer && Vrr.validPreset(pkg, (Integer) v)) ++n;
            e.remove(key);
            e.remove(PREF_APP_RATE_BOOT + pkg);  // v0.3.6: the boot key goes with the preset
        }
        e.apply();
        return n;
    }

    /** v0.0.6: rebuilds the 120Hz Doctor verdict from cached reads and local settings. No process; main thread ok. */
    static Vrr.Doctor refreshDoctor(Context c) {
        final Vrr.DoctorIn in = new Vrr.DoctorIn();
        in.helperAlive = Link.alive();
        // v0.0.9 audit: read the root flags once so the verdict cannot mix an old checked with a new granted state.
        final boolean rc = rootChecked, ro = rootOk;
        in.rootChecked = rc;
        in.rootOk = ro;
        final Vrr.VrrState st = vrr;
        in.dumpOk = st != null && st.parsed;
        if (st != null) in.vrr = st;
        final Vrr.Patch k = keys;
        in.keysOk = k != null && k.ok;
        if (k != null) {
            in.keysMissing.addAll(k.missing);
            for (int i = 0; i < Vrr.PATCH_KEYS.length; ++i) {
                final String key = Vrr.PATCH_KEYS[i];
                final Object v = k.values.get(key);
                in.patchValues[i] = v == null ? null : String.valueOf(v);
                if ("non-boolean".equals(v)) in.keysNonBool.add(key);
            }
        }
        in.mountKnown = rc && ro;
        in.mounted = ro && mounted;
        final Vrr.ActiveMode am = activeMode;  // v0.0.7 audit: snapshot volatile reads for one consistent verdict
        if (am != null) in.active = am;
        in.maxHz = maxHz;
        final Map<String, String> cur = readSettings(c, Vrr.K_FORCE_PAD, Vrr.K_PEAK, Vrr.K_MIN);  // v0.4.2: one batched read
        in.pad = cur.get(Vrr.K_FORCE_PAD);
        in.peak = cur.get(Vrr.K_PEAK);
        in.min = cur.get(Vrr.K_MIN);
        in.voteOn = voteOn(c);
        in.presets = appRates(c).size();
        final Vrr.Timestats t = timestats;
        in.timestatsParsed = t != null && t.parsed;
        in.fps = t != null ? t.displayRate : -1f;
        in.batteryTempC = readBatteryTempC(c);  // v0.1.2: thermal-protection caution in Doctor row 4
        in.batterySource = batterySource;  // v0.1.5: sysfs / dumpsys / broadcast / ""
        // v0.3.0: carry why an expired reading is unconfirmed into Doctor row 4 (and its dialog), like the battery line.
        in.batteryStaleKind = batteryStaleKind;
        in.batteryStaleAgeMs = batteryStaleAgeMs;
        // v0.1.4: the optional thermal auto-pause toggle and its current state (broker hysteresis, or the threshold).
        in.thermalPause = prefs(c).getBoolean("thermalPause", false);
        in.thermalPaused = thermalPausedNow(c, in.thermalPause, in.batteryTempC);
        // v0.3.9: Android power saving (PowerManager.isPowerSaveMode, no permission, 20 s cached) — Doctor row 4 shows
        // the 60 Hz cap caution and that the automatic re-vote is held until power saving ends.
        in.powerSave = readBatteryInfo(c).powerSave;
        final Vrr.Doctor d = Vrr.evaluateDoctor(in);
        doctor = d;
        return d;
    }

    // ------------------------------------------------------------------ diagnostics

    /** Collects everything a report needs. Run off the main thread. Long, Korean, then masked. */
    static String diagnose(Context c) {
        // v0.0.6 audit: read under the same busy lock as every action (bounded wait), so the cached state is never
        // half of an apply/vote while it is being summarised.
        boolean got = acquire();
        for (int i = 0; !got && i < 120; ++i) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return diag;
            }
            got = acquire();
        }
        if (!got) return diag;  // another action is still running: keep the previous summary
        try {
            return diagnoseLocked(c);
        } finally {
            release();
        }
    }

    private static String diagnoseLocked(Context c) {
        readDisplay(c);
        final boolean rooted = checkRoot(true);
        final boolean mnt;
        if (rooted) {
            mnt = isMounted();
        } else {
            // v0.0.6 audit: without root the mount and keys of an earlier root session are no longer known; never keep
            // showing the old "applied / false" values.
            mounted = false;
            mountLine = "";
            mnt = false;
        }
        final String visible = rooted ? readVisible() : "";
        if (!visible.isEmpty()) {
            visibleJson = visible;
            keys = Vrr.inspect(visible);
        } else {
            visibleJson = "";
            keys = new Vrr.Patch();
        }
        final String dump = dumpsysVrr();
        vrr = Vrr.parseDumpsys(dump);
        final Vrr.ActiveMode active = readActiveMode();
        if (active.parsed) noteActiveEvent(c, active.hz);  // v0.1.6: active-mode transition in the timeline
        final String displayOut = dumpsysDisplay();
        final Vrr.DisplayDump dd = Vrr.parseDisplayDumpsys(displayOut);
        displayDump = dd;

        String version = "?";
        try {
            version = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        final String oplus = prop("ro.build.version.oplusrom");
        final String ota = prop("ro.build.version.ota");
        final String env = Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")"
                + (oplus.isEmpty() ? "" : ", oplusrom " + oplus) + (ota.isEmpty() ? "" : ", ota " + ota);
        romEnv = Vrr.clip(Vrr.clean(env), 200);
        final SharedPreferences p = prefs(c);
        final StringBuilder b = new StringBuilder();
        b.append(Lang.ko("SmoothOS 진단 요약")).append(" v").append(version).append("\n");
        // v0.2.0: say which engine is built into the app and which one is in use (SmoothEngine N).
        b.append(Lang.ko("- SmoothEngine: ")).append(Packs.label()).append(Lang.ko(" · 내장 엔진: SmoothEngine ")).append(Packs.builtinNumber()).append("\n");
        // v1.1.0: the Lab engine selector (6 stable / 7 trial target frame rate / 8 trial NPU) and its choices
        final Choices engPick = Packs.choices();
        final String pick = engPick == null ? "6" : engPick.value("engine", Link::kept);
        b.append(Lang.ko("- 엔진 선택(실험실): ")).append("7".equals(pick) ? "7 · 시험(목표 프레임)" : "8".equals(pick) ? "8 · 시험(NPU 보간)" : "6 · 안정")
                .append(Lang.ko(" · 목표 프레임: ")).append(engPick == null ? "0" : engPick.value("more", Link::kept))
                .append(Lang.ko(" · NPU 스위치: ")).append(engPick != null && engPick.on("npu", Link::kept) ? Lang.ko("켜짐") : Lang.ko("꺼짐")).append("\n");
        // v0.3.1: engine.dll missing / damaged / rollback failed is stated honestly here too, never hidden as success.
        // v0.3.4: one atomic snapshot of (kind, detail), plus the recovery notice and problem once each.
        final Packs.State engState = Packs.stateSnapshot();
        final String engRecoveredKo = Packs.recoveredKo, engProblem = Packs.problem;
        if (engState.kind != Vrr.ENGINE_OK) b.append(Lang.ko("- 엔진 상태: ")).append(Vrr.engineStateKo(engState.kind, engState.detail)).append("\n");
        // v0.3.2: an automatic engine recovery (engine-before.dll put back as engine.dll) is stated here too.
        if (!engRecoveredKo.isEmpty()) b.append(Lang.ko("- 엔진 복구: ")).append(engRecoveredKo).append("\n");
        // v0.2.2 (self discovery, upstream CHANGELOG 0.25: a failed update now leaves its reason in the diagnostics): the
        // reason an engine change was refused or failed belongs in the diagnostics summary too (the whole text is masked below).
        if (!engProblem.isEmpty()) b.append(Lang.ko("- 엔진 문제: ")).append(engProblem).append("\n");
        // v0.3.8: an unfinished engine upload to the helper (next connection retries on its own) is stated here too.
        final String engUpload = Packs.uploadProblem;
        if (!engUpload.isEmpty()) b.append(Lang.ko("- 엔진 업로드: ")).append(engUpload).append("\n");
        b.append(Lang.ko("- 실기기 검증: 미검증 (OPD2515 순정/임시 루팅 실기기 확인 전, 코드·단위 테스트만)\n"));
        b.append(Lang.ko("- 모드: ")).append(rooted ? Lang.ko("임시 루팅(su) 사용 가능 — TouchIdle 완전 해제 가능") : Lang.ko("비루팅(순정) — 기본 보간 + 주사율 방어 (TouchIdle JSON은 수정 불가)")).append("\n");
        b.append(Lang.ko("- 기기: ")).append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")");
        if (!oplus.isEmpty()) b.append(", oplusrom ").append(oplus);
        if (!ota.isEmpty()) b.append(", ota ").append(ota);
        b.append("\n");
        // v0.2.5: GPU / renderer and how it compares with upstream's verified range (Snapdragon/Adreno, four devices).
        // Reuses the engine's Vulkan GPU line when there is one, else a one-time light EGL read; unreadable stays "미확인".
        final Vrr.GpuInfo gpu = gpuInfo(c);
        final String gpuKey = gpu.scope > 0 ? "s_report_gpu_in" : gpu.scope == 0 ? "s_report_gpu_out" : "s_report_gpu_unknown";
        b.append(Lang.ko("- ")).append(String.format(java.util.Locale.ROOT, Lang.raw(gpuKey, 1), gpu.display.isEmpty() ? Lang.ko("미확인") : gpu.display)).append("\n");
        // v0.2.4: the protected-window limit (browser secret mode, banking apps) by Android version, the same honest
        // notice as s_guard_note in the picture settings and s_guard_limit/s_guard_support in the unified report.
        if (Build.VERSION.SDK_INT < 34)
            b.append(Lang.ko("- 보호 창(비밀 모드·은행 앱): 미지원 — Android 12·13은 화면 캡처를 막는 창을 시스템이 알려 주지 않아 감지하지 못합니다(검게 보이면 보간을 끄거나 일반 탭 사용; Android 14 이상에서 지원)\n"));
        else
            b.append(Lang.ko("- 보호 창(비밀 모드·은행 앱): 지원 — Android 14 이상은 보호 창이 앞에 오면 보간을 잠시 멈추고 원래 화면을 보여 줍니다\n"));
        b.append(Lang.ko("- 현재 주사율: ")).append(String.format(java.util.Locale.ROOT, "%.1f Hz / 최대 %.1f Hz", hz, maxHz)).append("\n");
        final float batteryC = readBatteryTempC(c);
        final boolean batterySane = !Float.isNaN(batteryC) && batteryC >= -40f && batteryC <= 100f;
        final String batterySrc = Vrr.batterySource(batterySource);
        // v0.2.9: an expired reading says why ("갱신 오래됨(5분 초과 · 마지막 성공 N분 전)") next to 미확인.
        final String batteryWhy = batterySane ? "" : Vrr.batteryStaleKo(batteryStaleKind, batteryStaleAgeMs);
        b.append(Lang.ko("- 배터리: ")).append(batterySane ? String.format(java.util.Locale.ROOT, "%.1f°C", batteryC) : Lang.ko("미확인"));
        if (batterySane && !batterySrc.isEmpty()) b.append(Lang.ko(" · 읽기 출처: ")).append(batterySrc);
        else if (!batteryWhy.isEmpty()) b.append(Lang.ko(" · ")).append(batteryWhy);
        b.append("\n");
        if (Vrr.thermalCaution(batteryC)) {
            b.append(Lang.ko("  발열 보호 주의: 배터리 40°C 이상 — 시스템이 화면을 60Hz로 제한할 수 있으니 뜨거운 동안은 자동 재투표를 잠시 끄거나 [과열 시 자동 재투표 일시 중단]을 켜 두세요.\n"));
        }
        final String modes = Vrr.formatHzList(supportedHZ);
        b.append(Lang.ko("- 지원 주사율(Display.getSupportedModes): ")).append(modes.isEmpty() ? Lang.ko("확인 불가") : modes)
                .append(Lang.ko(" (최대 ")).append(String.format(java.util.Locale.ROOT, "%.0f Hz", maxHz)).append(Lang.ko(")\n"));
        b.append(Lang.ko("- 실제 활성 모드(cmd display get-active-mode 0): ")).append(active.parsed ? active.text() : (active.raw.isEmpty() ? Lang.ko("확인 불가") : Lang.ko("해석 불가: ") + active.raw)).append("\n");
        if (displayOut.trim().isEmpty()) {
            b.append(Lang.ko("- dumpsys display: 응답 없음\n"));
        } else {
            b.append(Lang.ko("- dumpsys display: mActiveModeId=")).append(dd.activeModeId >= 0 ? String.valueOf(dd.activeModeId) : Lang.ko("확인 불가"));
            if (dd.defaultModeId >= 0) b.append(Lang.ko(", mDefaultModeId=")).append(dd.defaultModeId);
            if (dd.priorities.isEmpty()) {
                b.append(Lang.ko(" · PRIORITY_* 투표 없음"));
            } else {
                b.append(Lang.ko(" · PRIORITY_* ")).append(dd.priorities.size()).append(Lang.ko("건: "));
                for (int i = 0; i < Math.min(6, dd.priorities.size()); ++i) {
                    if (i > 0) b.append(" | ");
                    b.append(dd.priorities.get(i));
                }
                if (dd.priorities.size() > 6) b.append(" | …");
            }
            b.append("\n");
        }
        final Map<String, Integer> rates = appRates(c);
        if (rates.isEmpty()) {
            b.append(Lang.ko("- 저장한 앱 프리셋(재부팅 시 시스템에서 초기화): 없음\n"));
        } else {
            b.append(Lang.ko("- 저장한 앱 프리셋(재부팅 시 시스템에서 초기화, 상단 버튼으로 다시 적용): "));
            for (Map.Entry<String, Integer> e : rates.entrySet()) b.append(e.getKey()).append('=').append(Vrr.rateHz(e.getValue())).append("Hz ");
            b.append("\n");
        }
        final Vrr.Timestats ts = readTimestats();
        b.append(Lang.ko("- SurfaceFlinger timestats 표시 주사율: "))
                .append(ts.parsed ? String.format(java.util.Locale.ROOT, "%.2f fps", ts.displayRate)
                        : Lang.ko("확인 불가(") + (timestatsNote.isEmpty() ? Lang.ko("timestats 꺼짐 또는 응답 없음") : timestatsNote) + ")")
                .append("\n");
        if (ts.parsed) {
            final int verdict = Vrr.fpsVerdict(ts.displayRate, active.parsed ? active.hz : -1f, maxHz);
            b.append(Lang.ko("- 실제 표시 FPS 판정: ")).append(verdictKo(verdict)).append("\n");
        }
        b.append(Lang.ko("- 재부팅 후 프리셋 안내(인앱, 권한 추가 없음): ")).append(p.getBoolean("rebootNotice", false) ? Lang.ko("켜짐") : Lang.ko("꺼짐")).append("\n");
        // v0.4.6: the in-process check state plus the persisted last record (last_check / last_ok / last_error) as one line.
        b.append(Lang.ko("- 업데이트 확인: ")).append(Update.checked.isEmpty() ? Lang.ko("아직 안 함") : Update.checked)
                .append(Update.why.isEmpty() ? "" : " (" + Update.why + ")");
        final String lastUpd = UpdateHistory.lastSummary(p.getLong(UpdateHistory.KEY_LAST_CHECK, 0L),
                p.getBoolean(UpdateHistory.KEY_LAST_OK, false), p.getString(UpdateHistory.KEY_LAST_ERROR, ""));
        if (!lastUpd.isEmpty()) b.append(Lang.ko(" · 마지막 기록 ")).append(lastUpd);
        b.append("\n");
        // v0.4.8: the last PackageInstaller result is diagnostics state too — [기록 비우기] keeps it and the report prints
        // the same UpdateHistory.installResultBlock line the card shows (classified INSTALL_FAILED_* reason included).
        final String lastInstall = UpdateHistory.installResultBlock(p.getInt(UpdateHistory.KEY_INSTALL_STATUS, UpdateHistory.INSTALL_PENDING),
                p.getLong(UpdateHistory.KEY_INSTALL_AT, 0L), p.getString(UpdateHistory.KEY_INSTALL_MSG, ""));
        if (!lastInstall.isEmpty()) b.append(Lang.ko("- 설치 결과: ")).append(lastInstall).append("\n");
        // v0.4.9: the last download result (ok / failed with the classified six-language reason) stays after
        // [기록 비우기] too and is printed with the same UpdateHistory.downloadResultBlock line the card shows.
        final String lastDownload = UpdateHistory.downloadResultBlock(p.getBoolean(UpdateHistory.KEY_DOWNLOAD_OK, false),
                p.getLong(UpdateHistory.KEY_DOWNLOAD_AT, 0L), p.getString(UpdateHistory.KEY_DOWNLOAD_MSG, ""));
        if (!lastDownload.isEmpty()) b.append(Lang.ko("- 받기 결과: ")).append(lastDownload).append("\n");
        b.append(Lang.ko("- 최고 주사율 특수값 1 전략: ")).append(p.getBoolean("peakOne", false) ? Lang.ko("켜짐(peak/min=1 요청)") : Lang.ko("꺼짐")).append("\n");
        b.append(Lang.ko("- TouchIdle 패치 마운트: ")).append(!rooted ? Lang.ko("확인 불가(비루팅)") : mnt ? Lang.ko("적용됨 (bind-mount)") : Lang.ko("미적용")).append("\n");
        if (!mountLine.isEmpty()) b.append(Lang.ko("  mount: ")).append(mountLine).append("\n");
        if (!visible.isEmpty()) {
            final Vrr.Patch k = Vrr.inspect(visible);
            b.append(Lang.ko("- oplus_vrr_config.json (system_server가 보는 값): 파싱 ")).append(k.ok ? "OK" : "실패(" + k.error + ")").append(" · ");
            for (String key : Vrr.PATCH_KEYS) b.append(key).append('=').append(k.values.getOrDefault(key, "?")).append(' ');
            b.append("\n");
            if (!k.missing.isEmpty()) b.append(Lang.ko("  없는 키: ")).append(String.join(", ", k.missing)).append("\n");
        } else {
            b.append(Lang.ko("- oplus_vrr_config.json: 읽지 못함(비루팅 또는 su 없음)\n"));
        }
        if (dump.isEmpty()) {
            b.append(Lang.ko("- dumpsys oplus_vrr_service: 응답 없음\n"));
            // v1.0.0: only when the system said the service cannot be found — a global build or another ROM — say
            // plainly what still works and what cannot. A missing helper alone never carries this line.
            if (serviceMissing) b.append(Lang.ko("- 이 ROM에는 ColorOS 주사율 서비스(oplus_vrr_service)가 없습니다 — 120Hz 투표·앱별 주사율·TouchIdle 해제는 동작하지 않고, 보간과 읽기 전용 진단만 안전하게 동작합니다.\n"));
        } else {
            b.append(Lang.ko("- dumpsys oplus_vrr_service 요약: parsed=")).append(vrr.parsed)
                    .append(" TouchIdleSwitch=").append(vrr.touchIdleSwitch)
                    .append(" adfr=").append(vrr.adfr)
                    .append(" hw=").append(vrr.hw)
                    .append(" sw=").append(vrr.sw)
                    .append(" mEnable=").append(vrr.beanEnable)
                    .append(" mHwEnable=").append(vrr.beanHw)
                    .append(" mSwEnable=").append(vrr.beanSw)
                    .append(" mTimeOut=").append(vrr.timeout)
                    .append(" mLowestRate=").append(vrr.lowestRate);
            if (!vrr.configSource.isEmpty()) b.append(" ConfigSource=").append(vrr.configSource);
            if (!vrr.systemSource.isEmpty()) b.append(" SystemSource=").append(vrr.systemSource);
            b.append("\n");
        }
        b.append(Lang.ko("- 주사율 설정값: "));
        final Map<String, String> settingNow = readSettings(c, Vrr.SETTING_KEYS);  // v0.4.2: one batched read of all five
        for (String key : Vrr.SETTING_KEYS) b.append(key).append('=').append(settingNow.get(key)).append(' ');
        b.append("\n");
        // v0.4.2: where the settings reads came from this run — the app ContentResolver or the adb-shell fallback —
        // and how often that fallback worked or failed, as one honest line (never hidden as if all reads were the app's).
        final Vrr.ReadCounts rc = settingReadCounts();
        b.append(Lang.ko("- 설정 읽기 출처(이번 실행 누적): ")).append(Vrr.settingReadSummaryKo(rc.app, rc.shellOk, rc.shellFail, rc.skipped)).append("\n");
        b.append(Lang.ko("- 자동 재투표: ")).append(p.getBoolean("autoRevote", true) ? Lang.ko("켜짐") : Lang.ko("꺼짐"))
                .append(Lang.ko(", 쿨다운 ")).append(p.getInt("revoteCooldownSec", 20)).append(Lang.ko("초"))
                .append(Lang.ko(", 이 앱에서 보낸 투표 ")).append(votesInWindow).append(Lang.ko("회(최근 10분 기준)\n"));
        b.append(Lang.ko("- 120Hz 투표(앱이 마지막으로 보낸 상태, 빠른 설정 타일과 공유): ")).append(voteOn(c) ? Lang.ko("켜짐") : Lang.ko("꺼짐"));
        if (voteOn(c)) b.append(Lang.ko(" — 전역 투표가 켜져 있으면 앱별 지정이 덮일 수 있음(Hz120Switch 실측)"));
        b.append("\n");
        final Bundle s = Link.status();
        if (s != null) {
            b.append(Lang.ko("- 보간: running=")).append(s.getBoolean("running", false))
                    .append(", stat=").append(s.getString("stat", "")).append("\n");
            // v0.1.5: the helper's own battery reading and where it came from (sysfs, or the dumpsys battery fallback).
            if (s.containsKey("batteryTempSource")) {
                final String bsrc = Vrr.batterySource(s.getString("batteryTempSource", ""));
                final float helperC = s.getFloat("batteryTempC", Float.NaN);
                b.append(Lang.ko("- 보간 프로그램 배터리 온도: ")).append(Vrr.batteryTempText(helperC))
                        .append(Lang.ko(" · 읽기 출처: ")).append(bsrc.isEmpty() ? Lang.ko("미확인") : bsrc);
                // v0.2.9: an expired helper reading says why instead of a bare 미확인 (kind + age from Broker.status).
                if (Float.isNaN(helperC)) {
                    final String helperWhy = Vrr.batteryStaleKo(s.getInt("batteryTempStaleKind", Vrr.BATTERY_AGE_OK), s.getLong("batteryTempAgeMs", -1L));
                    if (!helperWhy.isEmpty()) b.append(Lang.ko(" · ")).append(helperWhy);
                }
                b.append("\n");
            }
            if (s.containsKey("revotes")) {
                b.append(Lang.ko("- 보간 프로그램 자동 재투표: ")).append(s.getInt("revotes", 0)).append(Lang.ko("회"));
                if (s.getLong("lastRevoteAt", 0) > 0) b.append(Lang.ko(", 마지막 ")).append(time(s.getLong("lastRevoteAt", 0)));
                // v0.1.0 (self discovery, qoqoqi 0.23.5): record the rate right after the last automatic re-vote.
                final float after = s.getFloat("lastRevoteHz", -1f);
                if (after > 0f && after <= 1000f) b.append(Lang.ko(", 직후 주사율 ")).append(String.format(java.util.Locale.ROOT, "%.1f Hz", after));
                b.append("\n");
            }
            // v0.1.0: honest automatic re-vote back-off stage and next retry time (unknown when not connected).
            final boolean boKnown = s.containsKey("backoffStage");
            final int boStage = boKnown ? s.getInt("backoffStage", 0) : 0;
            final long boUntil = boKnown ? s.getLong("backoffUntil", 0) : 0;
            final long nowMs = System.currentTimeMillis();
            b.append(Lang.ko("- 자동 재투표 백오프: "));
            if (!boKnown) {
                b.append(Lang.ko("확인 불가(보간 프로그램 연결 안 됨)"));
            } else if (boStage <= 0) {
                b.append(Lang.ko("없음, 다음 자동 재투표 가능: 지금"));
            } else {
                final long step = Vrr.RevoteBackoff.stepFor(boStage);
                b.append(boStage).append(Lang.ko("단계 (")).append(step / 60000L).append(Lang.ko("분)"));
                if (boUntil > nowMs && boUntil - nowMs <= step + Vrr.RevoteBackoff.CLOCK_SLOP_MS) {
                    final long sec = Math.max(1L, (Math.min(boUntil - nowMs, step) + 999L) / 1000L);
                    b.append(Lang.ko(", 다음 자동 재투표 가능: ")).append(time(boUntil)).append(Lang.ko(" (남은 ")).append(sec).append(Lang.ko("초)"));
                } else {
                    b.append(Lang.ko(", 다음 자동 재투표 가능: 지금"));
                }
            }
            b.append("\n");
        } else {
            b.append(Lang.ko("- 보간: 연결 안 됨\n"));
            // v0.1.0: the back-off state lives in the broker; without it say so honestly instead of staying silent.
            b.append(Lang.ko("- 자동 재투표 백오프: 확인 불가(보간 프로그램 연결 안 됨)\n"));
        }
        // v0.1.4: the optional thermal auto-pause toggle, its current state and the battery reading (Korean diagnostics).
        final boolean thermalOn = p.getBoolean("thermalPause", false);
        final boolean thermalPaused = thermalOn && (s != null && s.containsKey("thermalPaused")
                ? s.getBoolean("thermalPaused", false) : Vrr.thermalPaused(true, false, batteryC));
        final String batteryText = batterySane ? String.format(java.util.Locale.ROOT, "%.1f°C", batteryC) : Lang.ko("미확인");
        b.append(Lang.ko("- 발열 시 자동 재투표 일시 중단: "));
        if (!thermalOn) b.append(Lang.ko("꺼짐"));
        else if (thermalPaused) b.append(Lang.ko("작동 중 — 현재 일시 중단 (배터리 ")).append(batteryText).append(Lang.ko(", 38.0°C 이하에서 자동 재개)"));
        else if (batterySane) b.append(Lang.ko("켜짐 — 감시 중 (배터리 ")).append(batteryText).append(Lang.ko(", 40.0°C 이상에서 멈춤)"));
        else b.append(Lang.ko("켜짐 — 배터리 온도 미확인(멈추지 않음)")).append(batteryWhy.isEmpty() ? "" : Lang.ko(" · ") + batteryWhy);
        b.append("\n");
        b.append(Lang.ko("- 연결: ")).append(Link.alive() ? Lang.ko("보간 프로그램 연결됨") : Lang.ko("연결 안 됨"))
                .append(Lang.ko(", 등록: ")).append(Starter.enrolled() ? Lang.ko("함") : Lang.ko("안 함")).append("\n");
        if (!p.getString("vrrLastProblem", "").isEmpty()) b.append(Lang.ko("- 마지막 문제: ")).append(p.getString("vrrLastProblem", "")).append("\n");
        final Vrr.Doctor doc = refreshDoctor(c);
        b.append(Lang.ko("- 120Hz Doctor: 주의 ")).append(doc.warnings).append(Lang.ko(" · 미확인 ")).append(doc.unknowns).append("\n");
        // v0.1.6: recent state-transition events (max 12), newest first; the whole diagnostics text is masked below.
        final String evText = Vrr.eventsText(eventEntries(c), Vrr.EVENT_MAX);
        b.append(Lang.ko("- 최근 상태 전환 이벤트 (최대 ")).append(Vrr.EVENT_MAX).append(Lang.ko("건): "));
        if (evText.isEmpty()) b.append(Lang.ko("없음")).append("\n");
        else b.append("\n").append(evText).append("\n");
        // v0.0.9: keep a snapshot of this completed check (max 16, local only) so changes can be shown next time.
        recordHistoryLocked(c);

        final String masked = Vrr.mask(b.toString());
        diag = masked;
        diagAt = time(System.currentTimeMillis());
        // v0.0.8: remember when the Doctor/diagnostics really ran, so the Doctor card can show the last check
        // time and advise checking again after 24 hours (an honest timestamp, not a background heartbeat).
        p.edit().putLong("lastCheckAt", System.currentTimeMillis()).apply();
        return masked;
    }

    /** v0.0.8: epoch ms of the last completed Doctor/diagnostics run, or 0 when it has never run. */
    static long lastCheckAt(Context c) {
        try {
            return Math.max(0, prefs(c).getLong("lastCheckAt", 0));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ Doctor check history (v0.0.9)

    private static void publishHistory() {
        histEntries = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(hist.entries));
    }

    private static void loadHistoryLocked(Context c) {
        if (histLoaded) return;
        hist = Vrr.parseHistory(prefs(c).getString(PREF_HISTORY, ""));
        // v0.1.2 audit: publish the list before the volatile flag, so another thread that sees histLoaded==true can
        // never read the stale empty list published before this load.
        publishHistory();
        histLoaded = true;
    }

    /** The saved Doctor snapshots, oldest first. Main thread ok: reads an immutable list loaded once. */
    static java.util.List<Vrr.Snapshot> historyEntries(Context c) {
        if (c != null && !histLoaded) {
            synchronized (HIST_LOCK) {
                loadHistoryLocked(c);
            }
        }
        return histEntries;
    }

    /** A short settings value for the snapshot: valid number, "null", or "" when unreadable. */
    private static String snapSettingValue(String v) {
        if (v == null || v.isEmpty() || "?".equals(v)) return "";
        final String t = v.trim();
        if ("null".equals(t)) return "null";
        return t.length() <= 12 && t.matches("(0|[1-9][0-9]{0,2})(\\.[0-9]{1,5})?") ? t : "";
    }

    /** Saves the snapshot of the diagnostics that just finished (diagnoseLocked only; the action lock is held). */
    private static void recordHistoryLocked(Context c) {
        final Vrr.Snapshot s = new Vrr.Snapshot();
        s.at = System.currentTimeMillis();
        s.bootId = bootId();
        s.bootStamp = s.at - android.os.SystemClock.elapsedRealtime();
        final Vrr.Doctor d = doctor;
        s.touch = d != null && d.beanEnable != null ? String.valueOf(d.beanEnable) : "";
        final boolean rc = rootChecked, ro = rootOk;
        s.mount = rc && ro ? (mounted ? "on" : "off") : "";
        final Map<String, String> cur = readSettings(c, Vrr.K_FORCE_PAD, Vrr.K_PEAK, Vrr.K_MIN);  // v0.4.2: one batched read
        s.floor = snapSettingValue(cur.get(Vrr.K_FORCE_PAD));
        s.peak = snapSettingValue(cur.get(Vrr.K_PEAK));
        s.min = snapSettingValue(cur.get(Vrr.K_MIN));
        final Vrr.ActiveMode am = activeMode;
        s.active = am != null && am.parsed ? String.format(java.util.Locale.ROOT, "%.2f", am.hz) : "";
        synchronized (HIST_LOCK) {
            loadHistoryLocked(c);
            Vrr.appendHistory(hist, s);
            prefs(c).edit().putString(PREF_HISTORY, Vrr.exportHistory(hist.entries)).apply();
            publishHistory();
        }
    }

    // ------------------------------------------------------------------ recent state-transition event timeline (v0.1.6)

    private static void publishEvents() {
        evEntries = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(evList));
    }

    private static void loadEventsLocked(Context c) {
        if (evLoaded) return;
        evList = new java.util.ArrayList<>(Vrr.parseEvents(prefs(c).getString(PREF_EVENTS, "")));
        publishEvents();
        evLoaded = true;
    }

    /** The saved recent events, oldest first. Main thread ok: reads an immutable list loaded once. */
    static java.util.List<Vrr.Event> eventEntries(Context c) {
        if (c != null && !evLoaded) {
            synchronized (EV_LOCK) {
                loadEventsLocked(c);
            }
        }
        return evEntries;
    }

    /** v0.1.6: appends one event to the local timeline (max 12; an identical last state only refreshes its time). */
    static void addEvent(Context c, int kind, String detail) {
        if (c == null) return;
        addEventAt(c, new Vrr.Event(System.currentTimeMillis(), kind, detail));
    }

    private static void addEventAt(Context c, Vrr.Event e) {
        synchronized (EV_LOCK) {
            loadEventsLocked(c);
            Vrr.appendEvent(evList, e);
            prefs(c).edit().putString(PREF_EVENTS, Vrr.exportEvents(evList)).apply();
            publishEvents();
        }
    }

    /**
     * v0.1.6: watches the live state (broker STATUS bundle) for the transitions that matter: automatic re-votes,
     * thermal pause entry / auto-resume and active-mode changes. The first look only sets the baseline; an unchanged
     * state adds nothing (Vrr.eventDiff). Cheap enough for the once-a-second UI refresh (main thread).
     */
    static void observeEvents(Context c, Bundle st) {
        if (c == null) return;
        final long now = System.currentTimeMillis();
        // v0.1.7 audit: baseline read/compare/update and the append run under one lock, so the once-a-second main-thread
        // observation and the diagnostics worker (noteActiveEvent / diagnose) can never interleave their baselines or
        // write the timeline out of order.
        synchronized (EV_LOCK) {
            loadEventsLocked(c);
            final SharedPreferences p = prefs(c);
            final boolean seen = p.getBoolean(PREF_EV_SEEN, false);
            final int prevRev = p.getInt(PREF_EV_REVOTES, -1);
            final int rev = st != null && st.containsKey("revotes") ? st.getInt("revotes", 0) : prevRev;
            final boolean thermalOn = p.getBoolean("thermalPause", false);
            final boolean haveThermal = st != null && st.containsKey("thermalPaused");
            final boolean paused = haveThermal ? thermalOn && st.getBoolean("thermalPaused", false) : p.getBoolean(PREF_EV_PAUSED, false);
            final boolean prevPaused = p.getBoolean(PREF_EV_PAUSED, false);
            final float tempC = st != null && st.containsKey("batteryTempC") ? st.getFloat("batteryTempC", Float.NaN) : readBatteryTempC(c);
            final String prevActive = p.getString(PREF_EV_ACTIVE, "");
            String curActive = "";
            if (st != null) curActive = Vrr.activeDetail(st.getFloat("curHz", -1f));
            if (curActive.isEmpty()) {
                final Vrr.ActiveMode am = activeMode;
                if (am != null && am.parsed) curActive = Vrr.activeDetail(am.hz);
            }
            final java.util.List<Vrr.Event> evs = Vrr.eventDiff(seen, prevRev, rev, prevPaused, paused, thermalOn, tempC, prevActive, curActive, now);
            final SharedPreferences.Editor ed = p.edit();
            boolean dirty = false;
            if (st != null && rev >= 0 && rev != prevRev) {
                ed.putInt(PREF_EV_REVOTES, rev);
                dirty = true;
            }
            if (haveThermal && paused != prevPaused) {
                ed.putBoolean(PREF_EV_PAUSED, paused);
                dirty = true;
            }
            if (!curActive.isEmpty() && !curActive.equals(prevActive)) {
                ed.putString(PREF_EV_ACTIVE, curActive);
                dirty = true;
            }
            if (st != null && !seen) {
                ed.putBoolean(PREF_EV_SEEN, true);
                dirty = true;
            }
            if (dirty) ed.apply();
            if (!evs.isEmpty()) {
                for (Vrr.Event e : evs) Vrr.appendEvent(evList, e);
                p.edit().putString(PREF_EVENTS, Vrr.exportEvents(evList)).apply();
                publishEvents();
            }
        }
    }

    /** v0.1.6: records an active-mode transition seen outside the broker STATUS (e.g. a diagnostics read). */
    static void noteActiveEvent(Context c, float hz) {
        if (c == null) return;
        final String cur = Vrr.activeDetail(hz);
        if (cur.isEmpty()) return;
        synchronized (EV_LOCK) {
            loadEventsLocked(c);
            final SharedPreferences p = prefs(c);
            final String prev = p.getString(PREF_EV_ACTIVE, "");
            if (cur.equals(prev)) return;
            p.edit().putString(PREF_EV_ACTIVE, cur).apply();
            // v0.1.6: a non-empty previous reading is the baseline; every later change is a real transition and is
            // recorded even when the broker has never connected (PREF_EV_SEEN is only the broker-status baseline flag).
            if (!prev.isEmpty()) {
                Vrr.appendEvent(evList, new Vrr.Event(System.currentTimeMillis(), Vrr.EV_ACTIVE, prev + ">" + cur));
                p.edit().putString(PREF_EVENTS, Vrr.exportEvents(evList)).apply();
                publishEvents();
            }
        }
    }

    /**
     * v0.1.7: forgets only the recent state-transition event timeline (eventTimeline) and returns how many events
     * were removed. Check history, per-app presets, settings, the 120 Hz vote and the transition baselines stay as
     * they are, so clearing the list never makes the next observation record the same state again.
     */
    static int clearEvents(Context c) {
        if (c == null) return 0;
        synchronized (EV_LOCK) {
            loadEventsLocked(c);
            final int n = evList.size();
            evList = new java.util.ArrayList<>();
            prefs(c).edit().remove(PREF_EVENTS).apply();
            publishEvents();
            return n;
        }
    }

    /** Forgets the saved Doctor snapshots only (settings, presets and the vote stay). Returns how many were removed. */
    static int clearHistory(Context c) {
        if (c == null) return 0;
        synchronized (HIST_LOCK) {
            loadHistoryLocked(c);
            final int n = hist.entries.size();
            hist = new Vrr.History();
            prefs(c).edit().remove(PREF_HISTORY).apply();
            publishHistory();
            return n;
        }
    }

    /** Korean diagnostics wording of a Vrr.fpsVerdict value (diagnostics stay Korean, like the rest). */
    private static String verdictKo(int verdict) {
        switch (verdict) {
            case Vrr.FPS_MATCH: return Lang.ko("활성 모드와 일치");
            case Vrr.FPS_LOWER: return Lang.ko("활성 모드보다 낮음(TouchIdle SW 강등·정지 화면 의심)");
            case Vrr.FPS_DIFF: return Lang.ko("활성 모드와 다름");
            case Vrr.FPS_TOP: return Lang.ko("최대 주사율에 가까움");
            case Vrr.FPS_LOW: return Lang.ko("최대 주사율보다 낮음");
            default: return Lang.ko("판정 불가");
        }
    }

    static String time(long ms) {
        return Vrr.time(ms);  // v0.1.0: shared with the one-tap report; range-checked, never throws
    }

    // ------------------------------------------------------------------ settings backup

    static Vrr.Config export(Context c) {
        final SharedPreferences p = prefs(c);
        final Vrr.Config cfg = new Vrr.Config();
        cfg.theme = p.getString("theme", "system");
        cfg.language = p.getString("language", "system");
        if (!java.util.Arrays.asList(Vrr.THEMES).contains(cfg.theme)) cfg.theme = "system";
        if (!java.util.Arrays.asList(Vrr.LANGUAGES).contains(cfg.language)) cfg.language = "system";
        cfg.updatePopup = p.getBoolean("updatePopup", true);
        cfg.autoRevote = p.getBoolean("autoRevote", true);
        cfg.thermalPause = p.getBoolean("thermalPause", false);  // v0.1.4
        cfg.peakOne = p.getBoolean("peakOne", false);
        cfg.revoteCooldownSec = Math.max(5, Math.min(600, p.getInt("revoteCooldownSec", 20)));
        // v0.0.5 audit: force_pad_floor_fps is a switch (any non-zero = 60 Hz floor), so export 0/60 only —
        // otherwise a device value like 30 exported a backup its own parser refused.
        final Map<String, String> cur = readSettings(c, Vrr.K_FORCE_PAD, Vrr.K_PEAK, Vrr.K_MIN, Vrr.K_USER, Vrr.K_OPLUS);  // v0.4.2: one batched read
        cfg.forcePadFloorFps = Vrr.normalizeFloor(intOr(cur.get(Vrr.K_FORCE_PAD), 0));
        cfg.peakRefreshRate = intOr(cur.get(Vrr.K_PEAK), 0);
        cfg.minRefreshRate = intOr(cur.get(Vrr.K_MIN), 0);
        cfg.userRefreshRate = intOr(cur.get(Vrr.K_USER), 0);
        final int custom = intOr(cur.get(Vrr.K_OPLUS), 0);
        cfg.oplusCustomizeScreenRefreshRate = Math.max(0, Math.min(7, custom));
        cfg.appRates.putAll(appRates(c));
        return cfg;
    }

    private static int intOr(String s, int def) {
        try {
            final double d = Double.parseDouble(s.trim());
            if (Double.isNaN(d) || Double.isInfinite(d) || d < 0 || d > 165) return def;  // v0.0.9: "NaN" used to round to 0
            return (int) Math.round(d);
        } catch (RuntimeException e) {
            return def;
        }
    }

    /** Saves a validated backup into settings and applies the refresh-rate values when possible. */
    static Result importConfig(Context c, Vrr.Config cfg) {
        // v0.0.7 audit: hold the shared busy lock (and refuse a null config) so an import cannot race diagnose/apply.
        if (cfg == null) return new Result(false, Lang.s("s_backup_bad"), false);
        if (!acquire()) return new Result(false, Lang.s("s_working"), false);
        lastProblem = "";
        try {
            // v0.1.3 audit: sanitise a hand-built Config too (parseBackup already checks these), so an invalid theme,
            // language, cooldown or range can never be written to settings or reach Lang.set.
            final String theme = java.util.Arrays.asList(Vrr.THEMES).contains(cfg.theme) ? cfg.theme : "system";
            final String language = java.util.Arrays.asList(Vrr.LANGUAGES).contains(cfg.language) ? cfg.language : "system";
            final int cooldown = Math.max(5, Math.min(600, cfg.revoteCooldownSec));
            final int floor = Vrr.normalizeFloor(cfg.forcePadFloorFps);
            final int peak = Math.max(0, Math.min(165, cfg.peakRefreshRate));
            int min = Math.max(0, Math.min(165, cfg.minRefreshRate));
            if (min > 0 && peak > 0 && min > peak) min = peak;
            final int user = Math.max(0, Math.min(165, cfg.userRefreshRate));
            final int custom = Math.max(0, Math.min(7, cfg.oplusCustomizeScreenRefreshRate));
            final SharedPreferences.Editor e = prefs(c).edit();
            e.putString("theme", theme).putString("language", language)
                    .putBoolean("updatePopup", cfg.updatePopup).putBoolean("autoRevote", cfg.autoRevote)
                    .putBoolean("thermalPause", cfg.thermalPause)
                    .putBoolean("peakOne", cfg.peakOne)
                    .putInt("revoteCooldownSec", cooldown).apply();
            // v0.0.4: restore the saved per-app presets too (replacing the current list); the user re-applies them with the top button.
            final SharedPreferences.Editor pe = prefs(c).edit();
            for (String k : new java.util.ArrayList<>(prefs(c).getAll().keySet()))
                if (k != null && (k.startsWith(PREF_APP_RATE) || k.startsWith(PREF_APP_RATE_BOOT))) pe.remove(k);
            int presets = 0;
            if (cfg.appRates != null) for (Map.Entry<String, Integer> x : cfg.appRates.entrySet()) {
                if (presets >= Vrr.APP_PRESET_MAX) break;
                if (x.getKey() == null || x.getValue() == null) continue;
                if (!Vrr.validPreset(x.getKey(), x.getValue())) continue;
                pe.putInt(PREF_APP_RATE + x.getKey(), x.getValue());
                ++presets;
            }
            pe.apply();
            Lang.set(language);
            final Map<String, String> vals = new LinkedHashMap<>();
            vals.put(Vrr.K_FORCE_PAD, String.valueOf(floor));
            vals.put(Vrr.K_PEAK, cfg.peakOne ? "1" : String.valueOf(peak));
            vals.put(Vrr.K_MIN, cfg.peakOne ? "1" : String.valueOf(min));
            vals.put(Vrr.K_USER, String.valueOf(user));
            vals.put(Vrr.K_OPLUS, String.valueOf(custom));
            Link.send();
            final Result r = applySettingsLocked(c, vals);
            final String base = r.ok ? Lang.s("s_backup_ok") : Lang.s("s_backup_ok") + " " + Lang.ko("(주사율 설정은 나중에 적용: ") + r.message + ")";
            return new Result(true, presets > 0 ? base + " " + Lang.f("s_preset_restored", presets) : base, false);
        } finally {
            release();
        }
    }

    /** 0..100 download progress guard etc. not here. */

    private ColorOs() {
    }
}
