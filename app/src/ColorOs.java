package dev.warage.smoothos;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Display;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
    static volatile long lastActionAt;
    static volatile String lastProblem = "";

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
        return c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ processes

    static R exec(String[] argv, String stdin, int timeoutSec) {
        try {
            final Process p = new ProcessBuilder(argv).start();
            final ByteArrayOutputStream out = new ByteArrayOutputStream(), err = new ByteArrayOutputStream();
            final Thread ro = reader(p.getInputStream(), out), re = reader(p.getErrorStream(), err);
            try (OutputStream os = p.getOutputStream()) {
                if (stdin != null) os.write(stdin.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                // the process may end before reading; its exit code says what happened
            }
            final boolean done = p.waitFor(Math.max(1, timeoutSec), TimeUnit.SECONDS);
            if (!done) {
                p.destroy();
                try {
                    p.waitFor(2, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
                return new R(-1, out.toString(StandardCharsets.UTF_8), "timeout");
            }
            ro.join(1000);
            re.join(1000);
            return new R(p.exitValue(), out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new R(-2, "", e.getClass().getSimpleName() + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new R(-3, "", "interrupted");
        }
    }

    private static Thread reader(InputStream in, ByteArrayOutputStream to) {
        final Thread t = new Thread(() -> {
            final byte[] b = new byte[8192];
            try (InputStream s = in) {
                for (int n; (n = s.read(b)) > 0; ) if (to.size() < 512 * 1024) to.write(b, 0, n);
            } catch (IOException ignored) {
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    /** Runs a fixed script through temporary root. `cmd` is always a constant built by this app, never user text. */
    static R su(String cmd, String stdin, int timeoutSec) {
        R r = exec(new String[]{"su", "-c", cmd}, stdin, timeoutSec);
        if (r.code == -2) r = exec(new String[]{"/system/bin/su", "-c", cmd}, stdin, timeoutSec);
        return r;
    }

    static boolean checkRoot(boolean fresh) {
        if (!fresh && rootChecked) return rootOk;
        final R r = su("id -u", null, 10);
        rootOk = r.ok() && r.out.trim().matches("(?s).*\\b0\\b.*");
        rootChecked = true;
        return rootOk;
    }

    // ------------------------------------------------------------------ state

    /** Cheap, no process: current and maximum refresh rate of the default display. */
    static void readDisplay(Context c) {
        try {
            final DisplayManager dm = c.getSystemService(DisplayManager.class);
            final Display d = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (d == null) return;
            hz = d.getRefreshRate();
            float mx = 0;
            for (Display.Mode m : d.getSupportedModes()) mx = Math.max(mx, m.getRefreshRate());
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
        if (Link.alive()) {
            final Bundle b = Link.shell(Vrr.OP_DUMPSYS_VRR, null, null);
            if (b != null && b.getInt("exit", -1) == 0 && b.getString("out", "").length() > 0) return b.getString("out", "");
        }
        R r = su("dumpsys oplus_vrr_service", null, 15);
        if (r.ok() && !r.out.isEmpty()) return r.out;
        r = exec(new String[]{"/system/bin/dumpsys", "oplus_vrr_service"}, null, 15);
        return r.ok() ? r.out : "";
    }

    static String readSetting(Context c, String key) {
        try {
            final String ns = Vrr.namespaceOf(key);
            final String v;
            if (ns.equals("global")) v = Settings.Global.getString(c.getContentResolver(), key);
            else if (ns.equals("secure")) v = Settings.Secure.getString(c.getContentResolver(), key);
            else v = Settings.System.getString(c.getContentResolver(), key);
            return v == null ? "null" : v;
        } catch (RuntimeException e) {
            return "?";
        }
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
        busy = true;
        lastProblem = "";
        try {
            if (!checkRoot(true)) return new Result(false, Lang.s("s_root_missing"), false);
            final boolean wasMounted = isMounted();
            final String original = readOriginal(wasMounted);
            if (original.isEmpty()) return new Result(false, Lang.ko("oplus_vrr_config.json을 읽지 못했습니다."), false);
            final Vrr.Patch p = Vrr.patch(original);
            keys = Vrr.inspect(original);
            if (!p.ok) {
                if (!p.missing.isEmpty()) return new Result(false, Lang.s("s_keys_missing") + String.join(", ", p.missing), true);
                return new Result(false, Lang.ko("패치 검증 실패: ") + p.error, false);
            }
            final R r = su(APPLY_SCRIPT, p.json, 30);
            if (!r.ok()) return new Result(false, Lang.ko("마운트 실패: ") + r.text(), false);
            final String back = readVisible();
            final Vrr.Patch check = Vrr.inspect(back);
            if (!check.ok || !check.missing.isEmpty()) return new Result(false, Lang.ko("되읽기 검증 실패"), false);
            for (String k : Vrr.PATCH_KEYS) {
                if (!"false".equals(check.values.get(k))) return new Result(false, Lang.ko("패치가 반영되지 않았습니다: ") + k, false);
            }
            mounted = true;
            visibleJson = back;
            keys = check;
            final R reboot = su("setprop ctl.restart zygote", null, 8);
            lastActionAt = System.currentTimeMillis();
            if (!reboot.ok()) return new Result(true, Lang.s("s_apply_ok") + " " + Lang.ko("(소프트 리부팅 실패: ") + reboot.text() + ")", false);
            return new Result(true, Lang.s("s_apply_ok"), false);
        } finally {
            busy = false;
        }
    }

    /** Unmounts the bind mount in PID 1's namespace, verifies it is gone, then soft reboots. */
    static Result restore(Context c) {
        busy = true;
        lastProblem = "";
        try {
            if (!checkRoot(true)) return new Result(false, Lang.s("s_root_missing"), false);
            final R r = su(RESTORE_SCRIPT, null, 20);
            if (r.err.contains("permission denied") || r.err.contains("not found")) return new Result(false, Lang.s("s_restore_bad") + r.text(), false);
            final boolean still = isMounted();
            if (still) return new Result(false, Lang.s("s_restore_bad") + r.text(), false);
            final R reboot = su("setprop ctl.restart zygote", null, 8);
            lastActionAt = System.currentTimeMillis();
            if (!reboot.ok()) return new Result(true, Lang.s("s_restore_ok") + " " + Lang.ko("(소프트 리부팅 실패: ") + reboot.text() + ")", false);
            return new Result(true, Lang.s("s_restore_ok"), false);
        } finally {
            busy = false;
        }
    }

    static Result softReboot() {
        if (!checkRoot(false)) return new Result(false, Lang.s("s_root_missing"), false);
        final R r = su("setprop ctl.restart zygote", null, 8);
        return r.ok() ? new Result(true, Lang.s("s_reboot_ok"), false) : new Result(false, Lang.s("s_reboot_bad") + r.text(), false);
    }

    // ------------------------------------------------------------------ refresh-rate defence (works without root)

    static Result vote(Context c, boolean on) {
        String why = "";
        if (Link.alive()) {
            final Bundle b = Link.shell(on ? Vrr.OP_VOTE_ON : Vrr.OP_VOTE_OFF, null, null);
            if (b != null) {
                final int exit = b.getInt("exit", -1);
                if (exit == 0) {
                    noteVote();
                    return new Result(true, Lang.s("s_vote_sent"), false);
                }
                why = b.getString("out", "") + " " + b.getString("err", "");
            }
        }
        if (checkRoot(false)) {
            final R r = su(on ? Vrr.VOTE_ON : Vrr.VOTE_OFF, null, 10);
            if (r.ok()) {
                noteVote();
                return new Result(true, Lang.s("s_vote_sent"), false);
            }
            why = r.text();
        }
        return new Result(false, why.trim().isEmpty() ? Lang.s("s_vote_need") : Lang.s("s_vote_bad") + why.trim(), false);
    }

    private static void noteVote() {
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
        if (Link.alive()) {
            final Bundle b = Link.shell(restore ? Vrr.OP_SETTINGS_RESTORE : Vrr.OP_SETTINGS_PUT, key, value);
            if (b != null && b.getInt("exit", -1) == 0) return "";
            if (b != null) return Lang.s("s_vote_bad") + b.getString("err", "") + " " + b.getString("out", "");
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
        return Lang.s("s_vote_need");
    }

    /** Applies the five values after saving the device's originals once. `values` holds validated strings. */
    static Result applySettings(Context c, Map<String, String> values) {
        final SharedPreferences p = prefs(c);
        final SharedPreferences.Editor save = p.edit();
        for (Map.Entry<String, String> e : values.entrySet()) {
            final String k = e.getKey();
            if (!Vrr.validSettingValue(k, e.getValue())) return new Result(false, Lang.s("s_invalid_value") + k + " = " + e.getValue(), false);
            if (!p.contains(PREF_ORIG + k)) save.putString(PREF_ORIG + k, readSetting(c, k));
        }
        save.apply(); // originals exist before anything is written
        for (Map.Entry<String, String> e : values.entrySet()) {
            final String why = putSetting(c, e.getKey(), e.getValue(), false);
            if (!why.isEmpty()) return new Result(false, why, false);
            prefs(c).edit().putString(PREF_VAL + e.getKey(), e.getValue()).apply();
        }
        return new Result(true, Lang.s("s_values_applied"), false);
    }

    static Result restoreSettings(Context c) {
        final SharedPreferences p = prefs(c);
        boolean any = false;
        final StringBuilder bad = new StringBuilder();
        for (String k : Vrr.SETTING_KEYS) {
            final String orig = p.getString(PREF_ORIG + k, null);
            if (orig == null) continue;
            any = true;
            final String why = putSetting(c, k, orig, true);
            if (!why.isEmpty()) bad.append("\n").append(k).append(": ").append(why);
        }
        if (!any) return new Result(false, Lang.s("s_values_noorig"), false);
        return new Result(bad.length() == 0, bad.length() == 0 ? Lang.s("s_values_restored") : Lang.s("s_vote_bad") + bad, false);
    }

    // ------------------------------------------------------------------ diagnostics

    /** Collects everything a report needs. Run off the main thread. Long, Korean, then masked. */
    static String diagnose(Context c) {
        readDisplay(c);
        final boolean rooted = checkRoot(true);
        final boolean mnt = rooted && isMounted();
        final String visible = rooted ? readVisible() : "";
        if (!visible.isEmpty()) {
            visibleJson = visible;
            keys = Vrr.inspect(visible);
        }
        final String dump = dumpsysVrr();
        vrr = Vrr.parseDumpsys(dump);

        String version = "?";
        try {
            version = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        final String oplus = prop("ro.build.version.oplusrom");
        final String ota = prop("ro.build.version.ota");
        final SharedPreferences p = prefs(c);
        final StringBuilder b = new StringBuilder();
        b.append(Lang.ko("SmoothOS 진단 요약")).append(" v").append(version).append("\n");
        b.append(Lang.ko("- 실기기 검증: 미검증 (OPD2515 순정/임시 루팅 실기기 확인 전, 코드·단위 테스트만)\n"));
        b.append(Lang.ko("- 모드: ")).append(rooted ? Lang.ko("임시 루팅(su) 사용 가능 — TouchIdle 완전 해제 가능") : Lang.ko("비루팅(순정) — 기본 보간 + 주사율 방어 (TouchIdle JSON은 수정 불가)")).append("\n");
        b.append(Lang.ko("- 기기: ")).append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")");
        if (!oplus.isEmpty()) b.append(", oplusrom ").append(oplus);
        if (!ota.isEmpty()) b.append(", ota ").append(ota);
        b.append("\n");
        b.append(Lang.ko("- 현재 주사율: ")).append(String.format(java.util.Locale.ROOT, "%.1f Hz / 최대 %.1f Hz", hz, maxHz)).append("\n");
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
        } else {
            b.append(Lang.ko("- dumpsys oplus_vrr_service 요약: parsed=")).append(vrr.parsed)
                    .append(" TouchIdleSwitch=").append(vrr.touchIdleSwitch)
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
        for (String key : Vrr.SETTING_KEYS) b.append(key).append('=').append(readSetting(c, key)).append(' ');
        b.append("\n");
        b.append(Lang.ko("- 자동 재투표: ")).append(p.getBoolean("autoRevote", true) ? Lang.ko("켜짐") : Lang.ko("꺼짐"))
                .append(Lang.ko(", 쿨다운 ")).append(p.getInt("revoteCooldownSec", 20)).append(Lang.ko("초"))
                .append(Lang.ko(", 이 앱에서 보낸 투표 ")).append(votesInWindow).append(Lang.ko("회(최근 10분 기준)\n"));
        final Bundle s = Link.status();
        if (s != null) {
            b.append(Lang.ko("- 보간: running=")).append(s.getBoolean("running", false))
                    .append(", stat=").append(s.getString("stat", "")).append("\n");
            if (s.containsKey("revotes")) {
                b.append(Lang.ko("- 보간 프로그램 자동 재투표: ")).append(s.getInt("revotes", 0)).append(Lang.ko("회"));
                if (s.getLong("lastRevoteAt", 0) > 0) b.append(Lang.ko(", 마지막 ")).append(time(s.getLong("lastRevoteAt", 0)));
                b.append("\n");
            }
        } else {
            b.append(Lang.ko("- 보간: 연결 안 됨\n"));
        }
        b.append(Lang.ko("- 연결: ")).append(Link.alive() ? Lang.ko("보간 프로그램 연결됨") : Lang.ko("연결 안 됨"))
                .append(Lang.ko(", 등록: ")).append(Starter.enrolled() ? Lang.ko("함") : Lang.ko("안 함")).append("\n");
        if (!p.getString("vrrLastProblem", "").isEmpty()) b.append(Lang.ko("- 마지막 문제: ")).append(p.getString("vrrLastProblem", "")).append("\n");

        final String masked = Vrr.mask(b.toString());
        diag = masked;
        diagAt = time(System.currentTimeMillis());
        return masked;
    }

    static String time(long ms) {
        if (ms <= 0) return Lang.s("s_unknown");
        return DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms));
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
        cfg.revoteCooldownSec = Math.max(5, Math.min(600, p.getInt("revoteCooldownSec", 20)));
        cfg.forcePadFloorFps = intOr(readSetting(c, Vrr.K_FORCE_PAD), 0);
        cfg.peakRefreshRate = intOr(readSetting(c, Vrr.K_PEAK), 0);
        cfg.minRefreshRate = intOr(readSetting(c, Vrr.K_MIN), 0);
        cfg.userRefreshRate = intOr(readSetting(c, Vrr.K_USER), 0);
        final int custom = intOr(readSetting(c, Vrr.K_OPLUS), 0);
        cfg.oplusCustomizeScreenRefreshRate = Math.max(0, Math.min(7, custom));
        return cfg;
    }

    private static int intOr(String s, int def) {
        try {
            final double d = Double.parseDouble(s.trim());
            if (d < 0 || d > 165) return def;
            return (int) Math.round(d);
        } catch (RuntimeException e) {
            return def;
        }
    }

    /** Saves a validated backup into settings and applies the refresh-rate values when possible. */
    static Result importConfig(Context c, Vrr.Config cfg) {
        final SharedPreferences.Editor e = prefs(c).edit();
        e.putString("theme", cfg.theme).putString("language", cfg.language)
                .putBoolean("updatePopup", cfg.updatePopup).putBoolean("autoRevote", cfg.autoRevote)
                .putInt("revoteCooldownSec", cfg.revoteCooldownSec).apply();
        Lang.set(cfg.language);
        final Map<String, String> vals = new LinkedHashMap<>();
        vals.put(Vrr.K_FORCE_PAD, String.valueOf(cfg.forcePadFloorFps));
        vals.put(Vrr.K_PEAK, String.valueOf(cfg.peakRefreshRate));
        vals.put(Vrr.K_MIN, String.valueOf(cfg.minRefreshRate));
        vals.put(Vrr.K_USER, String.valueOf(cfg.userRefreshRate));
        vals.put(Vrr.K_OPLUS, String.valueOf(cfg.oplusCustomizeScreenRefreshRate));
        Link.send();
        final Result r = applySettings(c, vals);
        return new Result(true, r.ok ? Lang.s("s_backup_ok") : Lang.s("s_backup_ok") + " " + Lang.ko("(주사율 설정은 나중에 적용: ") + r.message + ")", false);
    }

    /** 0..100 download progress guard etc. not here. */

    private ColorOs() {
    }
}
