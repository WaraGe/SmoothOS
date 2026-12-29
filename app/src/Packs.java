package dev.warage.smoothos;

import static dev.warage.smoothos.Lang.t;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * The engine that took the place of the one in the app, on the app's side, and the one before it to go back to. It stays until a
 * newer one, or a newer app, arrives; if it keeps stopping, the one before is back, and in the end the one in the app.
 */
final class Packs {
    static volatile Pack pack;
    private static volatile Pack before;
    private static volatile Choices own;  // of the engine in the app
    private static volatile int number;  // of the engine in the app
    static volatile String problem = "";
    static volatile boolean busy;
    /**
     * v0.3.1: the honest state of the engine file on disk (Vrr.ENGINE_*) and a short detail, kept in the preferences so
     * a damaged engine.dll or a failed rollback stays visible after a restart instead of silently looking fine.
     * v0.3.4: the kind and its detail are one immutable record behind a single volatile reference, so every reader
     * (ColorOs.diagnoseLocked, Starter.report, MainActivity, Vrr.stateReport) sees a matching pair.
     */
    static final class State {
        final int kind;
        final String detail;

        State(int kind, String detail) {
            this.kind = kind;
            this.detail = detail == null ? "" : detail;
        }
    }

    private static volatile State state = new State(Vrr.ENGINE_OK, "");
    private static volatile boolean stateLoaded;
    /**
     * v0.3.2: the last automatic engine recovery (engine-before.dll put back as engine.dll), for the engine card and
     * diagnostics in the app's language and in Korean. Cleared when an engine is put in or taken out again.
     */
    static volatile String recovered = "", recoveredKo = "";
    /** v0.3.5: the recovery notice is kept in the preferences too, so it is still shown after a restart. */
    private static final String RECOVERED = "engineRecovered", RECOVERED_KO = "engineRecoveredKo";
    private static final String FAILED = "engineFailed", LEFT = "engineLeft";
    private static final String STATE = "engineState", STATE_DETAIL = "engineDetail";
    /** v0.2.2 audit: the temp file an engine change is written to before the atomic rename. */
    private static final String NEXT = "engine-new.dll";
    /** v0.3.6: the engine file in use and the one before it, by name in the app's files directory. */
    private static final String ENGINE_FILE = "engine.dll", BEFORE_FILE = "engine-before.dll";

    /**
     * v0.3.6: the file operations the engine files need, behind one small interface. The app uses the real files
     * directory ({@link Disk}); the JVM test (PacksFsTest) swaps in an in-memory fake disk and drives the real
     * load / recover / customOff code paths.
     */
    interface Fs {
        boolean exists(String name);

        byte[] read(String name, int max) throws IOException;

        void write(String name, byte[] data) throws IOException;

        /** v0.3.8: returns true when the file is gone afterwards (deleted, or it was not there). */
        boolean delete(String name);

        void move(String from, String to) throws IOException;
    }

    /** The real app files directory. */
    private static final class Disk implements Fs {
        private final File dir;

        Disk(File dir) {
            this.dir = dir;
        }

        private File at(String name) {
            return new File(dir, name);
        }

        @Override
        public boolean exists(String name) {
            return at(name).exists();
        }

        @Override
        public byte[] read(String name, int max) throws IOException {
            return Pack.read(at(name), max);
        }

        @Override
        public void write(String name, byte[] data) throws IOException {
            Files.write(at(name).toPath(), data);
        }

        @Override
        public boolean delete(String name) {
            final File f = at(name);
            return f.delete() || !f.exists();
        }

        @Override
        public void move(String from, String to) throws IOException {
            Files.move(at(from).toPath(), at(to).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
    }

    /** v0.3.6: the disk in use. null means the app's real files directory; only the JVM FakeFs test sets a fake one. */
    static volatile Fs fs;

    private static Fs files(Context c) {
        final Fs f = fs;
        return f != null ? f : new Disk(c.getFilesDir());
    }

    /** v0.3.4: one atomic (kind, detail) snapshot of the engine-file state; never null. */
    static State stateSnapshot() {
        return state;
    }

    /** v0.3.1: Vrr.ENGINE_OK, or why engine.dll on disk is missing, damaged or failed to roll back. */
    static int state() {
        return state.kind;
    }

    /** v0.3.1: the short reason kept with {@link #state()} ("" when there is none). */
    static String stateDetail() {
        return state.detail;
    }

    /**
     * v0.3.8: the last engine upload to the helper did not finish (refused, cut short, error). "" when it did.
     * Shown in the engine card and diagnostics; the next connection sends the engine again on its own.
     */
    static volatile String uploadProblem = "";
    static final int UPLOAD_OK = 0, UPLOAD_REFUSED = 1, UPLOAD_MOVED = 2, UPLOAD_ERROR = 3;

    /** v0.3.8: records the engine upload state — cleared on success, an honest retry note on a failure. */
    static void noteUpload(int kind, String why) {
        if (kind == UPLOAD_OK) {
            uploadProblem = "";
            return;
        }
        final String base;
        switch (kind) {
            case UPLOAD_REFUSED:
                base = t("보간 도우미가 엔진을 받지 못했습니다. 다음 연결에서 자동으로 다시 시도합니다.",
                        "The helper did not take the engine. It will be tried again automatically at the next connection.");
                break;
            case UPLOAD_MOVED:
                base = t("보간 도우미가 바뀌어 엔진 보내기를 멈췄습니다. 다음 연결에서 자동으로 다시 보냅니다.",
                        "The helper changed mid-upload, so sending the engine stopped. It will be sent again automatically at the next connection.");
                break;
            default:
                base = t("보간 도우미에 엔진을 보내지 못했습니다. 다음 연결에서 자동으로 다시 시도합니다.",
                        "The engine could not be sent to the helper. It will be tried again automatically at the next connection.");
        }
        final String w = clipMessage(why == null ? "" : why);
        uploadProblem = w.isEmpty() ? base : base + " " + w;
    }

    /** v0.3.5: sets the recovery notice (English, Korean) and persists it across restarts; "" clears the stored one. */
    private static void rememberRecovered(Context c, String ko, String en) {
        recoveredKo = ko == null ? "" : ko;
        recovered = en == null ? "" : en;
        if (Link.prefs != null) Link.prefs.edit().putString(RECOVERED, recovered).putString(RECOVERED_KO, recoveredKo).apply();
    }

    private static String clipMessage(String s) {
        return Vrr.clip(Vrr.clean(s == null ? "" : s), 160);
    }

    /** v0.3.2 audit: a message for an exception that may carry no text (a bare NullPointerException and the like). */
    private static String why(Throwable e) {
        final String m = e.getMessage();
        return m == null || m.isEmpty() ? String.valueOf(e) : m;
    }

    private static void rememberState(Context c, int s, String detail) {
        final String d = clipMessage(detail);
        final State prev = state;
        final boolean wasLoaded = stateLoaded;
        stateLoaded = true;
        if (wasLoaded && prev.kind == s && prev.detail.equals(d)) return;  // v0.3.4: no repeated writes for the same pair
        final State snap = new State(s, d);
        state = snap;
        if (Link.prefs != null) Link.prefs.edit().putInt(STATE, snap.kind).putString(STATE_DETAIL, snap.detail).apply();
    }

    private static void clearState(Context c) {
        // v0.3.2 audit: shorten when stateLoaded is still false, too — a take() or recovery that happens before the
        // first load() must not leave an old damaged / rollback-failed state behind in the preferences.
        final State cur = state;
        if (!stateLoaded || cur.kind != Vrr.ENGINE_OK || !cur.detail.isEmpty()) rememberState(c, Vrr.ENGINE_OK, "");
    }

    /** The one-line message of an engine-file state for the engine card and the diagnostics (Korean / English). */
    private static String stateMessage(int kind, String detail) {
        final String base;
        switch (kind) {
            case Vrr.ENGINE_ABSENT:
                base = t("engine.dll이 없어 앱에 든 엔진으로 동작 중이며, 직전 엔진 파일(engine-before.dll)이 복원되지 않은 채 남아 있습니다. ",
                        "engine.dll is missing, so the engine in the app is in use; the previous engine file (engine-before.dll) was left behind without being restored. ");
                break;
            case Vrr.ENGINE_CORRUPT:
                base = t("engine.dll을 쓸 수 없어 앱에 든 엔진으로 돌아왔습니다. ",
                        "engine.dll could not be used, so the engine in the app is back. ");
                break;
            case Vrr.ENGINE_ROLLBACK_FAILED:
                base = t("직전 엔진 복원에 실패해 앱에 든 엔진으로 돌아왔습니다. ",
                        "Restoring the previous engine failed, so the engine in the app is back. ");
                break;
            case Vrr.ENGINE_LEFTOVER:
                base = t("engine.dll을 지우지 못해 다시 넣은 엔진 파일이 남아 있습니다. 다음 시작 때 다시 지웁니다. ",
                        "engine.dll could not be removed, so the engine file is still on disk; the next start tries to remove it again. ");
                break;
            default:
                return "";
        }
        final String d = clipMessage(detail);
        return d.isEmpty() ? base.trim() : base + d;
    }

    /** The DLL as it was given out: it is kept whole, so there is one form of an engine everywhere. */
    private static Pack open(Context c, byte[] dll) throws IOException {
        final Pack p;
        try (InputStream in = c.getAssets().open("engine.cer")) {
            p = Pack.any(Pack.inside(dll), Pack.key(in));
        }
        p.dll = dll;
        if (!p.maker.isEmpty()) {
            if (!custom()) throw new IOException(t("이 앱을 만든 사람의 엔진이 아닙니다. 직접 만들었거나 믿는 사람이 만든 것이면 실험실에서 ‘직접 만든 엔진 허용’을 켜고 다시 넣으세요.", "This engine is not from the maker of this app. If you built it yourself or trust who did, turn on ‘Allow custom engines’ in the Lab and put it in again."));
            if (!makers().contains(p.maker)) throw new Unknown(p);
        } else if (p.number < number) throw new Pack.Overtaken(t("앱에 든 엔진이 더 새것이라 쓰지 않습니다.", "Not used: the engine in the app is newer."));
        here(p.choices);
        return p;
    }

    /** By somebody the user has not been asked about. */
    private static final class Unknown extends IOException {
        final Pack pack;

        Unknown(Pack p) {
            super("maker");
            pack = p;
        }
    }

    /** An engine by a new maker, until the user has been asked about it. */
    static volatile Pack asking;

    /** Engines that somebody else built and signed may be put in. */
    static boolean custom() {
        return Link.prefs.getBoolean("custom", false);
    }

    private static java.util.Set<String> makers() {
        return new java.util.HashSet<>(Link.prefs.getStringSet("makers", new java.util.HashSet<>()));
    }

    /** v0.3.2: an engine file signed by the maker of this app. Recovery keeps such a backup even when custom engines are off. */
    private static boolean official(Context c, String name) {
        try (InputStream in = c.getAssets().open("engine.cer")) {
            return Pack.officialDll(files(c).read(name, Pack.MAX), Pack.key(in));
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** The user trusts who made this one: it goes in, and later ones by the same key without a question. Not on the main thread. */
    static void trust(Context c, Pack p) {
        final java.util.Set<String> all = makers();
        all.add(p.maker);
        Link.prefs.edit().putStringSet("makers", all).apply();
        take(c, 0, () -> p.dll);
    }

    /**
     * Turns custom engines on, or off: then none stays, and nobody is trusted any more.
     * v0.3.4: turning them off saves the setting first and does the file work off the main thread, because checking
     * an unknown backup (up to 16 MB read + RSA verification in Packs.official) froze the UI. `customOff` runs on a
     * daemon thread; the broker and the screen pick up the result through the next load / one-second refresh.
     */
    static void custom(Context c, boolean on) {
        if (on) {
            Link.prefs.edit().putBoolean("custom", true).apply();
            return;
        }
        // v0.3.0 audit: a pending "trust this new maker?" answer belongs to custom engines. Turning them off must
        // withdraw it too; otherwise the next refresh still shows the trust dialog and its button would then fail
        // (take() refuses a custom engine while custom() is false), leaving a confusing problem message.
        asking = null;
        Link.prefs.edit().putBoolean("custom", false).remove("makers").apply();
        final Context app = c.getApplicationContext();
        final Thread t = new Thread(() -> customOff(app), "fg-custom");
        t.setDaemon(true);
        try {
            t.start();
        } catch (RuntimeException | Error e) {  // a refused thread start must not crash the settings screen
            problem = t("엔진 설정은 저장했지만 정리를 시작하지 못했습니다. 앱을 다시 열어 주세요.",
                    "The engine setting was saved but the cleanup could not start. Open the app again.");
        }
    }

    /** v0.3.4: the file work of custom(false), off the main thread: keep or drop the leftover backup, take out a foreign engine. */
    static void customOff(Context c) {
        synchronized (Packs.class) {
            final Fs d = files(c);
            final boolean exists = d.exists(BEFORE_FILE);
            if (before != null) {
                // v0.3.3: the keep/delete decision is a pure function (Vrr.engineBackupKeep), checked in VrrTest.
                if (!Vrr.engineBackupKeep(true, !before.maker.isEmpty(), exists, false)) {
                    before = null;
                    if (exists) d.delete(BEFORE_FILE);
                }
            } else if (exists) {
                // v0.3.1 audit: a backup whose engine is not known in memory (e.g. left by an interrupted restore)
                // must not stay behind as a custom engine file once custom engines are off.
                // v0.3.2 audit: an official engine left in engine-before.dll is not a custom one — keep it for
                // recovery. Only a custom or unreadable backup goes, and with it the missing-engine state that
                // described it. v0.3.4: the read + RSA check (official) runs here on the background thread.
                if (!Vrr.engineBackupKeep(false, false, true, official(c, BEFORE_FILE))) {
                    d.delete(BEFORE_FILE);
                    final State st = state;
                    if (st.kind == Vrr.ENGINE_ABSENT) clearState(c);
                }
            }
        }
        if (foreign()) dropForeign(c);
        // v0.3.1 audit: do not wipe the problem drop() has just recorded (a failed rollback); with the state OK
        // and nothing wrong, clear the old message as before.
        final State st = state;
        problem = st.kind == Vrr.ENGINE_OK ? "" : stateMessage(st.kind, st.detail);
    }

    /** The engine in use is not from the maker of this app. */
    static boolean foreign() {
        final Pack p = pack;
        return p != null && !p.maker.isEmpty();
    }

    /**
     * v0.3.8: drops the foreign engine that is in use right now (custom engines turned off), naming that exact engine
     * so a late call cannot take out a different, freshly installed official engine. Skips while another engine
     * change is busy; the running take() checks again in its finally.
     */
    private static void dropForeign(Context c) {
        final Pack cur = pack;
        if (cur != null && !cur.maker.isEmpty()) drop(c, cur.id, "");
    }

    /** Which choices are for this device. */
    private static void here(Choices c) {
        c.here(android.os.Build.MANUFACTURER, name -> {
            try {
                return Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, name) != null;
            } catch (ReflectiveOperationException | RuntimeException e) {
                return false;
            }
        });
    }

    /**
     * v0.3.2: engine recovery at startup — puts the previous engine left in engine-before.dll back as engine.dll after
     * checking it like any engine (signature, edition, API, number, custom engines setting). Returns true when it is
     * in use again. When the backup cannot be used, records `unusableState` with `unusableDetail` and the backup's own
     * reason; when moving it back fails, records ENGINE_ROLLBACK_FAILED with the reason (the backup stays for the next
     * try). Either way the broker is told which engine is really in effect now.
     * v0.3.4: a backup that cannot be used for good (overtaken, another edition, custom engines off, unknown maker,
     * damaged) is dropped once and the state is shown, instead of reading and verifying up to 16 MB again on every
     * load(). Only a read or move failure (transient) keeps it for the next load; the decision is the pure function
     * Vrr.engineBackupRetry, checked by VrrTest.
     */
    private static boolean recover(Context c, int unusableState, String unusableDetail) {
        final Fs disk = files(c);
        final byte[] dll;
        try {
            dll = disk.read(BEFORE_FILE, Pack.MAX);
        } catch (IOException | RuntimeException e) {
            // could not read the backup file (a disk error): transient, keep it and retry on the next load
            final String other = clipMessage(why(e));
            final String d = unusableDetail == null || unusableDetail.isEmpty() ? "engine-before.dll: " + other
                    : clipMessage(unusableDetail) + " · engine-before.dll: " + other;
            final int kind = Vrr.engineBackupRetry(true, false, false) == Vrr.BACKUP_DROP ? Vrr.ENGINE_CORRUPT : unusableState;
            rememberState(c, kind, d);
            final State st = state;
            problem = stateMessage(st.kind, st.detail);
            return false;
        }
        final Pack p;
        try {
            p = open(c, dll);
        } catch (IOException | RuntimeException e) {
            final String other = clipMessage(why(e));
            final String d = unusableDetail == null || unusableDetail.isEmpty() ? "engine-before.dll: " + other
                    : clipMessage(unusableDetail) + " · engine-before.dll: " + other;
            final boolean drop = Vrr.engineBackupRetry(true, false, true) == Vrr.BACKUP_DROP;
            final int kind = drop ? Vrr.ENGINE_CORRUPT : unusableState;
            if (drop) {
                disk.delete(BEFORE_FILE);
                rememberState(c, kind, d + " · " + t("복구할 수 없는 백업이라 정리했습니다.", "Removed because the backup could not be restored."));
            } else {
                rememberState(c, kind, d);
            }
            final State st = state;
            problem = stateMessage(st.kind, st.detail);
            return false;
        }
        try {
            disk.move(BEFORE_FILE, ENGINE_FILE);
        } catch (IOException | RuntimeException e) {
            final String other = clipMessage(why(e));
            // a move failure is transient: keep engine-before.dll for the next load (Vrr.engineBackupRetry → KEEP)
            if (Vrr.engineBackupRetry(true, true, false) == Vrr.BACKUP_KEEP) { /* kept on disk */ }
            rememberState(c, Vrr.ENGINE_ROLLBACK_FAILED, "engine-before.dll: " + other);
            problem = t("남아 있던 직전 엔진 파일(engine-before.dll)을 되돌리지 못해 앱에 든 엔진으로 동작합니다. ",
                    "Could not put the leftover previous engine file (engine-before.dll) back, so the engine in the app is in use. ") + other;
            return false;
        }
        pack = p;
        before = null;
        clearState(c);
        Link.prefs.edit().putBoolean("foreign", foreign()).apply();
        rememberRecovered(c, Lang.ko("남아 있던 직전 엔진(engine-before.dll)을 engine.dll로 되돌려 복구했습니다: ") + p.name,
                t("남아 있던 직전 엔진(engine-before.dll)을 engine.dll로 되돌려 복구했습니다: ",
                "Recovered the previous engine that was left in engine-before.dll: ") + p.name);
        problem = "";
        return true;
    }

    /** What was put in before this process started. Not on the main thread. */
    static synchronized void load(Context c) {
        final Fs disk = files(c);
        // v0.2.2 audit: a temp file left behind by an interrupted take() (process killed between write and rename) is
        // removed here instead of staying in the files directory for good.
        // v0.3.7 audit: not while a take() is running — its engine-new.dll is written outside the lock and deleting
        // it here made the following move fail (a second load() comes from Link.send() on its own thread).
        if (!busy && disk.exists(NEXT)) disk.delete(NEXT);
        if (!stateLoaded) {
            stateLoaded = true;
            if (Link.prefs != null) {
                final int k = Link.prefs.getInt(STATE, Vrr.ENGINE_OK);
                final String d = Link.prefs.getString(STATE_DETAIL, "");
                state = new State(k, d == null ? "" : d);
                // v0.3.5: a recovery notice recorded before a restart is still shown (engine card, report, diagnostics)
                final String rs = Link.prefs.getString(RECOVERED, ""), rk = Link.prefs.getString(RECOVERED_KO, "");
                recovered = rs == null ? "" : rs;
                recoveredKo = rk == null ? "" : rk;
            }
        }
        // v0.3.8: a dropped engine whose engine.dll could not be deleted stays on disk (ENGINE_LEFTOVER, or a
        // rollback-failed state left with the file because the delete failed first). Retry the delete before
        // reading engine.dll, so the engine we dropped is never read back as if nothing had happened.
        if (pack == null && Vrr.engineLeftover(state.kind, disk.exists(ENGINE_FILE))) {
            final State left = state;
            if (!disk.delete(ENGINE_FILE)) {
                rememberState(c, left.kind, left.detail);
                final State st = state;
                problem = stateMessage(st.kind, st.detail);
                return;
            }
            if (left.kind == Vrr.ENGINE_LEFTOVER) {
                clearState(c);
                problem = "";
            }
        }
        // v0.3.2 audit: one pure decision (Vrr.engineFix) for what the files on disk call for.
        final int fix = Vrr.engineFix(pack != null, disk.exists(ENGINE_FILE), disk.exists(BEFORE_FILE));
        if (fix == Vrr.ENGINE_FIX_READ && pack != null) {
            // the engine in memory is in use and its file is there: nothing to read; a leftover state in the
            // preferences (e.g. saved before a take() that ran before the first load()) is stale now.
            clearState(c);
            return;
        }
        if (fix == Vrr.ENGINE_FIX_RECOVER) {
            // v0.3.2 engine recovery: engine.dll is gone while engine-before.dll is still there (an interrupted or
            // failed rollback). Put the previous engine back instead of leaving it stranded; recover() states the
            // honest missing / rollback-failed state when it cannot, and resyncs the broker either way.
            // v0.3.2 audit: Link.engine() is called from here, not inside recover(), and only when the engine in
            // memory has changed (or may have changed on disk): when a leftover backup cannot be used and nothing
            // else changed, queueing engine() on every load would call load() again and again for ever.
            final boolean wasInUse = pack != null;
            // v0.3.3 audit: a custom engine that vanished is taken out when the recovered backup is official, just
            // like the damaged-engine path below says so.
            final boolean wasForeign = wasInUse && !pack.maker.isEmpty();
            if (wasInUse) {
                pack = null;
                before = null;
                Link.prefs.edit().putBoolean("foreign", false).apply();
            }
            final boolean inUseNow = recover(c, Vrr.ENGINE_ABSENT, "");
            // v0.3.4: the recovery notice is decided by Vrr.recoveredNotice: cleared when nothing was recovered,
            // prefixed with the custom-engine-taken-out sentence when a vanished custom engine came back official.
            final boolean customOut = inUseNow && wasForeign && pack != null && pack.maker.isEmpty();
            rememberRecovered(c, Vrr.recoveredNotice(inUseNow, customOut, recoveredKo, Lang.ko("직접 만든 엔진을 뺐습니다. ")),
                    Vrr.recoveredNotice(inUseNow, customOut, recovered, t("직접 만든 엔진을 뺐습니다. ", "The custom engine was taken out. ")));
            if (wasInUse || inUseNow) Link.engine();
            return;
        }
        if (fix == Vrr.ENGINE_FIX_VANISHED) {
            // v0.3.2 audit: engine.dll disappeared under a running engine and there is no backup to restore. v0.3.1
            // called this ENGINE_ABSENT, whose wording claims engine-before.dll was left behind; say what really
            // happened, go back to the engine in the app and tell the broker.
            pack = null;
            before = null;
            rememberRecovered(c, "", "");  // v0.3.3 audit: no stale recovery notice next to the vanished-engine problem
            Link.prefs.edit().putBoolean("foreign", false).apply();
            rememberState(c, Vrr.ENGINE_CORRUPT, t("실행 중 engine.dll이 사라졌습니다(복구할 백업 없음)", "engine.dll disappeared while in use (no backup to restore)"));
            final State vanishedState = state;
            problem = stateMessage(vanishedState.kind, vanishedState.detail);
            Link.engine();
            return;
        }
        if (fix == Vrr.ENGINE_FIX_NONE) {
            // nothing on disk: a clean built-in engine, or a saved damaged / failed-rollback state that stays visible
            // until a new engine is put in.
            final State saved = state;
            if (saved.kind != Vrr.ENGINE_OK) problem = stateMessage(saved.kind, saved.detail);
            return;
        }
        // ENGINE_FIX_READ with nothing in memory: read and check engine.dll as before.
        try {
            // v0.2.2 audit: read at most Pack.MAX bytes; Files.readAllBytes read a whole (possibly huge) file first and
            // checked the size only after it was all in memory.
            final Pack p = open(c, disk.read(ENGINE_FILE, Pack.MAX));
            if (disk.exists(BEFORE_FILE)) try {
                before = open(c, disk.read(BEFORE_FILE, Pack.MAX));
            } catch (IOException e) {  // the app has overtaken this one
                disk.delete(BEFORE_FILE);
            }
            pack = p;
            clearState(c);  // a sound engine.dll is in use again
            // v0.3.5: keep a restored recovery notice (load() read it from the preferences); a new engine clears it in take()
            if (!Vrr.recoveredRestored(fix)) rememberRecovered(c, "", "");
        } catch (IOException e) {
            final boolean overtaken = e instanceof Pack.Overtaken;
            final boolean wasForeign = Link.prefs != null && Link.prefs.getBoolean("foreign", false);
            final String reason = clipMessage(why(e));
            disk.delete(ENGINE_FILE);
            // v0.3.1 audit: the flag described the files just deleted; keeping it made a later official engine's load
            // failure claim that a custom engine had been taken out.
            Link.prefs.edit().putBoolean("foreign", false).apply();
            if (overtaken) {
                // an update of the app has overtaken it, as a rule: quiet, as before
                disk.delete(BEFORE_FILE);
                problem = "";
                clearState(c);
                rememberRecovered(c, "", "");
                Link.engine();
            } else if (disk.exists(BEFORE_FILE)) {
                final boolean ok = recover(c, Vrr.ENGINE_CORRUPT, reason);
                if (ok) {
                    // v0.3.2 engine recovery: the damaged engine.dll is gone and the previous engine left in
                    // engine-before.dll is back in place.
                    rememberRecovered(c, Vrr.recoveredNotice(true, wasForeign, recoveredKo, Lang.ko("직접 만든 엔진을 뺐습니다. ")),
                            Vrr.recoveredNotice(true, wasForeign, recovered, t("직접 만든 엔진을 뺐습니다. ", "The custom engine was taken out. ")));
                } else {
                    // recover() recorded the honest state and problem (corrupt engine and why the backup could not be
                    // used, or a failed rollback); only add the custom-engine sentence when that engine was foreign.
                    final State st = state;
                    if (wasForeign && st.kind == Vrr.ENGINE_CORRUPT)
                        problem = t("직접 만든 엔진을 뺐습니다. ", "The custom engine was taken out. ") + problem;
                }
                Link.engine();
            } else {
                // v0.3.1 audit: a damaged or refused engine.dll used to vanish silently (the message appeared only
                // when the foreign flag happened to be set). Say it and keep the reason across restarts.
                rememberState(c, Vrr.ENGINE_CORRUPT, reason);
                final State st = state;
                problem = (wasForeign ? t("직접 만든 엔진을 뺐습니다. ", "The custom engine was taken out. ") : "")
                        + stateMessage(st.kind, st.detail);
                Link.engine();
            }
        }
    }

    /**
     * v0.4.4: the engine card's size and SHA-256 summary of the engine DLL in use, derived from the Pack object
     * itself and cached for that instance (the card is refreshed once a second; hashing a 16 MiB engine every tick
     * would be waste). Empty / 0 for the built-in engine in the app. The digest is computed locally from the exact
     * bytes whose signature was verified in {@link #open(Context, byte[])}.
     */
    private static volatile Pack metaPack;
    private static volatile String metaSha = "";
    private static volatile long metaSize;

    private static void syncMeta() {
        final Pack p = pack;
        if (p == metaPack) return;
        if (p == null || p.dll == null) {
            metaPack = p;
            metaSha = "";
            metaSize = 0L;
            return;
        }
        metaSha = UpdateFeed.sha256Hex(p.dll);
        metaSize = p.dll.length;
        metaPack = p;
    }

    /** v0.4.4: 64-hex SHA-256 of the whole engine DLL file in use, or "" for the built-in engine / on failure. */
    static String engineSha() {
        syncMeta();
        return metaSha;
    }

    /** v0.4.4: byte size of the whole engine DLL file in use, or 0 for the built-in engine. */
    static long engineSize() {
        syncMeta();
        return metaSize;
    }

    /** The number of the engine in use. */
    static int number() {
        final Pack p = pack;
        return p == null ? number : p.number;
    }

    /** v0.2.0: the number of the engine built into the app (assets/engine.txt), whatever engine is in use. */
    static int builtinNumber() {
        return number;
    }

    /** For the first line of a report: which engine, without having to unpack the diagnostics. */
    static String label() {
        final Pack p = pack;
        return Feedback.engine(number(), p == null ? "" : p.name, foreign(), trying());
    }

    /** The one to go back to; "": the one in the app. */
    static String before() {
        final Pack p = before;
        return p == null ? "" : p.name;
    }

    /** The engine to offer, or null. */
    static News.Engine offer() {
        final News n = Update.news();
        final java.util.Set<Integer> not = new java.util.HashSet<>();
        not.add(Link.prefs.getInt(FAILED, 0));
        not.add(Link.prefs.getInt(LEFT, 0));
        return n == null || foreign() ? null : n.above(number(), trials(), not);
    }

    static boolean trials() {
        return Link.prefs.getBoolean("trials", false);
    }

    /** In use, but not given out for everyone. */
    static boolean trying() {
        final Pack p = pack;
        final News n = Update.news();
        return p != null && p.maker.isEmpty() && (n == null || !n.settled(p.number));
    }

    /** The user looks again: an engine left by hand may be offered once more. One that kept stopping is not. */
    static void again() {
        Link.prefs.edit().remove(LEFT).apply();
    }

    static String tag(int number) {
        return "engine-" + (Which.EDITION.equals("general") ? "" : Which.EDITION + "-") + number;
    }

    /**
     * From the button: the engine offered. Not on the main thread.
     * v0.4.4: the DLL download now shares the pure-Java UpdateFeed.fetchEngine with the APK download — the same
     * Redirects.follow loop (the asset URL answers 302 to release-assets.githubusercontent.com, every hop checked by
     * Vrr.downloadUrl's exact-host allowlist), a bounded read (Pack.MAX), and the published
     * frame-interpolation.dll.sha256 compared when it exists (HTTP 404 = none published; any other checksum failure
     * refuses the engine).
     */
    static void fetch(Context c) {
        final News.Engine e = offer();
        if (e != null) take(c, e.number, () -> {
            final UpdateFeed.Engine got = Update.fetchEngine(tag(e.number));
            if (!got.ok()) {
                final String why = got.why == null ? "" : got.why;
                if ("sha256 mismatch".equals(why) || "checksum".equals(why))
                    throw new IOException(t("엔진 체크섬이 맞지 않아 넣지 않았습니다.", "The engine checksum did not match, so it was not put in.") + " (" + why + ")");
                if (why.startsWith("HTTP "))
                    throw new IOException(t("엔진을 받지 못했습니다. 응답 ", "Could not download the engine. Response ") + why.substring(5));
                throw new IOException(t("엔진을 받지 못했습니다. 인터넷 연결을 확인하고 다시 누르세요.", "Could not download the engine. Check the internet connection and press again.") + " (" + why + ")");
            }
            return got.dll;
        });
    }

    /** Puts in an engine, a DLL, if it is one of ours. Whatever is wrong with it leaves the one before in place. `want`: its number, 0 for any. */
    static void take(Context c, int want, java.util.concurrent.Callable<byte[]> from) {
        synchronized (Packs.class) {
            if (busy) return;
            busy = true;
        }
        problem = "";
        final Fs d = files(c);
        boolean restoreFailed = false;
        String restoreWhy = "";
        try {
            final byte[] dll = from.call();
            // v0.3.2 audit: a provider that returns nothing is a failed take with a plain reason, not an NPE text.
            if (dll == null) throw new IOException(t("엔진 파일이 비어 있습니다.", "The engine file is empty."));
            final Pack p = open(c, dll);
            if (want != 0 && p.number != want) throw new IOException(t("받은 엔진의 번호가 다릅니다: ", "The engine has another number: ") + p.number);
            d.write(NEXT, p.dll);
            synchronized (Packs.class) {
                final Pack was = pack;
                // v0.3.7 audit: custom engines may have been turned off while the download ran. customOff() skipped its
                // drop() while this take was busy, so never install a foreign engine now.
                if (!p.maker.isEmpty() && !custom())
                    throw new IOException(t("직접 만든 엔진 허용이 꺼져 있어 넣지 않았습니다.", "Custom engines are off, so it was not put in."));
                boolean movedOld = false;
                try {
                    if (was != null && !was.id.equals(p.id)) {
                        d.move(ENGINE_FILE, BEFORE_FILE);
                        movedOld = true;
                        before = was;
                    }
                    d.move(NEXT, ENGINE_FILE);
                } catch (IOException | RuntimeException e) {
                    // v0.3.0 audit: if putting the new engine in place fails after the old one was moved aside, put
                    // the old engine file back now.
                    // v0.3.1 audit: moving file -> old replaced the earlier backup file, so that engine's file is
                    // gone; after a successful restore claim no previous engine (before used to point at a file
                    // that no longer exists). If the restore fails too, engine.dll is missing while engine-before
                    // still holds the old engine: never keep pack = was as if it were in use.
                    if (movedOld) {
                        try {
                            d.move(BEFORE_FILE, ENGINE_FILE);
                            before = null;
                        } catch (IOException | RuntimeException restore) {
                            restoreFailed = true;
                            restoreWhy = clipMessage(why(restore));
                            before = null;
                            pack = null;
                            forget();
                        }
                    }
                    throw e;
                }
                forget();
                pack = p;
                // v0.3.2 audit: starting from the engine in the app (no engine before the new one), an old
                // engine-before.dll still on disk is an orphan from an earlier failed restore; it must not later
                // look like the engine before the new one.
                if (before == null && d.exists(BEFORE_FILE)) d.delete(BEFORE_FILE);
                // v0.3.7 audit: a foreign backup brought in by this take while custom engines were turned off mid-take
                // goes here just as customOff() would remove it.
                if (before != null && !before.maker.isEmpty() && !custom()) {
                    before = null;
                    if (d.exists(BEFORE_FILE)) d.delete(BEFORE_FILE);
                }
                clearState(c);  // a new engine is in place: an old damaged / failed-rollback state no longer applies
                // v0.3.3 audit: clear the recovery notice only when an engine really went in (a failed take that kept
                // the engine in place no longer wipes it).
                rememberRecovered(c, "", "");
                Link.prefs.edit().putBoolean("foreign", foreign()).apply();
            }
            Link.engine();
            Link.send();
        } catch (Unknown e) {
            asking = e.pack;
        } catch (Exception e) {
            final String msg = e instanceof IOException && e.getMessage() != null ? e.getMessage() : String.valueOf(e);
            if (restoreFailed) {
                // v0.3.1: the rollback itself failed; say so and make the broker use the engine the disk really has
                // (no engine.dll) instead of leaving the old engine running while the files say it is gone.
                rememberState(c, Vrr.ENGINE_ROLLBACK_FAILED, restoreWhy);
                rememberRecovered(c, "", "");  // v0.3.3 audit: the engine in use is gone, so an old recovery notice no longer fits
                problem = t("새 엔진을 넣지 못했고 직전 엔진 파일도 되돌리지 못해 앱에 든 엔진으로 돌아왔습니다. ",
                        "Could not put in the new engine, and could not put the previous engine file back either; the engine in the app is in use. ") + clipMessage(msg);
                Link.prefs.edit().putBoolean("foreign", false).apply();
                Link.engine();
            } else {
                problem = msg;
            }
        } finally {
            busy = false;
            // v0.2.2 audit: a temp file that was not renamed into place (failed move, wrong number, refused engine) is
            // removed instead of leaking in the files directory.
            if (d.exists(NEXT)) d.delete(NEXT);
            // v0.3.7 audit: customOff() skips drop() while busy; if custom engines were turned off mid-take and a
            // foreign engine is still in use, take it out now instead of leaving it running with custom engines off.
            // v0.3.8: drops only the foreign engine seen now (named by id), never a newer official one.
            if (!custom()) dropForeign(c);
        }
    }

    /** Back to the engine before, or to the one in the app. `why`: it kept stopping; "" if the user wants it so. */
    static void drop(Context c, String why) {
        drop(c, null, why);
    }

    /**
     * v0.3.2: the broker reported that the engine `id` kept stopping. Drop it only if that engine is still the one in
     * use — another engine may have been put in, or an engine change may be in progress — so a late report cannot take
     * out the wrong engine.
     */
    static void dropFailed(Context c, String id, String why) {
        if (id == null || id.isEmpty()) return;
        drop(c, id, why);
    }

    private static void drop(Context c, String expectedId, String why) {
        synchronized (Packs.class) {
            final Pack was = pack, to = before;
            if (was == null || busy) return;
            if (expectedId != null && !expectedId.equals(was.id)) return;
            if (was.maker.isEmpty()) Link.prefs.edit().putInt(why.isEmpty() ? LEFT : FAILED, was.number).apply();
            pack = null;
            before = null;
            rememberRecovered(c, "", "");
            final Fs d = files(c);
            // v0.3.8: fs.delete now reports whether the file is really gone; a failed delete of engine.dll must not
            // be hidden as a clean drop (the file would be read back at the next start).
            boolean removed = d.delete(ENGINE_FILE);
            boolean restoreFailed = false;
            boolean restored = false;
            String restoreWhy = "";
            if (to != null) {
                try {
                    d.move(BEFORE_FILE, ENGINE_FILE);
                    pack = to;
                    restored = true;
                } catch (IOException | RuntimeException e) {  // then the one in the app
                    // v0.3.1 audit: this restore failure used to be silent whenever `why` was empty (the user's "go
                    // back" button, or custom engines off): the backup was deleted and the app quietly fell back
                    // to the built-in engine as if it had worked.
                    // v0.3.2 audit: keep engine-before.dll for the recovery at the next load instead of deleting the
                    // only copy of the previous engine.
                    restoreFailed = true;
                    restoreWhy = clipMessage(why(e));
                }
            } else if (d.exists(BEFORE_FILE)) {
                d.delete(BEFORE_FILE);  // an orphan backup with no engine before it
            }
            if (restoreFailed) {
                // v0.3.8: when engine.dll could not be removed either, say it stays on disk (load retries the delete)
                final String detail = removed || restored ? restoreWhy
                        : clipMessage(restoreWhy + " · " + t("engine.dll을 지우지 못해 남아 있습니다. 다음 시작 때 다시 지웁니다.", "engine.dll could not be removed and stays on disk; the next start tries again."));
                rememberState(c, Vrr.ENGINE_ROLLBACK_FAILED, detail);
                problem = (why.isEmpty() ? "" : why + " ")
                        + t("직전 엔진을 되돌리지 못해 앱에 든 엔진으로 돌아왔습니다. ",
                        "Could not go back to the previous engine, so the one in the app is back. ") + detail;
            } else if (!removed && !restored) {
                // v0.3.8: the dropped engine.dll could not be deleted and no backup replaced it: honest leftover state
                rememberState(c, Vrr.ENGINE_LEFTOVER, "");
                final State st = state;
                problem = (why.isEmpty() ? "" : why + " ") + stateMessage(st.kind, st.detail);
            } else {
                clearState(c);
                problem = why.isEmpty() ? "" : (pack == null
                        ? t("받은 엔진이 계속 멈춰 앱에 든 엔진으로 돌아왔습니다. ", "The downloaded engine kept stopping, so the one in the app is back. ")
                        : t("새 엔진이 계속 멈춰 직전 엔진으로 돌아왔습니다. ", "The new engine kept stopping, so the one before it is back. ")) + why;
            }
            forget();
            Link.prefs.edit().putBoolean("foreign", foreign()).apply();
        }
        Link.engine();
        Link.send();
    }

    /** What the engine in use can be told. */
    static Choices choices() {
        final Pack p = pack;
        return p == null ? own : p.choices;
    }

    static void init(Context c) {
        try (InputStream in = c.getAssets().open("engine.txt")) {
            final String said = new String(Pack.read(in, 1 << 20), java.nio.charset.StandardCharsets.UTF_8);
            // v0.2.1 audit: strict single `number N` line (no silent skip of a malformed or duplicated line, no
            // uncaught NumberFormatException on a trusted-at-build asset that is still parsed at startup).
            number = Pack.engineNumber(said);
            final Choices ours = Choices.parse(said);
            here(ours);
            own = ours;
        } catch (IOException | RuntimeException e) {  // it is in the app
            throw new IllegalStateException("engine.txt: " + e.getMessage(), e);
        }
    }

    /** Switches for one trial say nothing about the next engine, even under the same name. The ordinary ones stay as they are. */
    private static void forget() {
        final SharedPreferences.Editor e = Link.prefs.edit();
        for (String k : Link.prefs.getAll().keySet()) if (k.startsWith(Link.CHOICE + "FG_")) e.remove(k);
        e.apply();
    }

    /**
     * v0.3.6: starts the JVM FakeFs test (PacksFsTest) from a clean slate. Nothing in the app calls this; the test
     * swaps in a fake {@link Fs} right after it and drives the real load / recover / customOff code.
     */
    static void resetForTest() {
        synchronized (Packs.class) {
            pack = null;
            before = null;
            own = null;
            number = 0;
            problem = "";
            busy = false;
            asking = null;
            state = new State(Vrr.ENGINE_OK, "");
            stateLoaded = false;
            recovered = "";
            recoveredKo = "";
            uploadProblem = "";
            fs = null;
        }
    }

    private Packs() {
    }
}
