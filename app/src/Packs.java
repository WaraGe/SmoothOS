package dev.warage.smoothos;

import static dev.warage.smoothos.Lang.t;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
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
     */
    private static volatile int state;
    private static volatile String stateDetail = "";
    private static volatile boolean stateLoaded;
    private static final String FAILED = "engineFailed", LEFT = "engineLeft";
    private static final String STATE = "engineState", STATE_DETAIL = "engineDetail";
    /** v0.2.2 audit: the temp file an engine change is written to before the atomic rename. */
    private static final String NEXT = "engine-new.dll";

    private static File file(Context c) {
        return new File(c.getFilesDir(), "engine.dll");
    }

    private static File old(Context c) {
        return new File(c.getFilesDir(), "engine-before.dll");
    }

    /** v0.3.1: Vrr.ENGINE_OK, or why engine.dll on disk is missing, damaged or failed to roll back. */
    static int state() {
        return state;
    }

    /** v0.3.1: the short reason kept with {@link #state()} ("" when there is none). */
    static String stateDetail() {
        return stateDetail;
    }

    private static String clipMessage(String s) {
        return Vrr.clip(Vrr.clean(s == null ? "" : s), 160);
    }

    private static void rememberState(Context c, int s, String detail) {
        state = s;
        stateDetail = clipMessage(detail);
        stateLoaded = true;
        if (Link.prefs != null) Link.prefs.edit().putInt(STATE, s).putString(STATE_DETAIL, stateDetail).apply();
    }

    private static void clearState(Context c) {
        if (state != Vrr.ENGINE_OK || !stateDetail.isEmpty()) rememberState(c, Vrr.ENGINE_OK, "");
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

    /** The user trusts who made this one: it goes in, and later ones by the same key without a question. Not on the main thread. */
    static void trust(Context c, Pack p) {
        final java.util.Set<String> all = makers();
        all.add(p.maker);
        Link.prefs.edit().putStringSet("makers", all).apply();
        take(c, 0, () -> p.dll);
    }

    /** Turns custom engines on, or off: then none stays, and nobody is trusted any more. */
    static void custom(Context c, boolean on) {
        if (!on) {
            // v0.3.0 audit: a pending "trust this new maker?" answer belongs to custom engines. Turning them off must
            // withdraw it too; otherwise the next refresh still shows the trust dialog and its button would then fail
            // (take() refuses a custom engine while custom() is false), leaving a confusing problem message.
            asking = null;
            synchronized (Packs.class) {
                if (before != null && !before.maker.isEmpty()) {
                    before = null;
                    old(c).delete();
                } else if (before == null && old(c).exists()) {
                    // v0.3.1 audit: a backup whose engine is not known in memory (e.g. left by an interrupted restore)
                    // must not stay behind as a custom engine file once custom engines are off.
                    old(c).delete();
                }
            }
            if (foreign()) drop(c, "");
            // v0.3.1 audit: do not wipe the problem drop() has just recorded (a failed rollback); with the state OK
            // and nothing wrong, clear the old message as before.
            problem = state == Vrr.ENGINE_OK ? "" : stateMessage(state, stateDetail);
        }
        final SharedPreferences.Editor e = Link.prefs.edit().putBoolean("custom", on);
        if (!on) e.remove("makers");
        e.apply();
    }

    /** The engine in use is not from the maker of this app. */
    static boolean foreign() {
        final Pack p = pack;
        return p != null && !p.maker.isEmpty();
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

    /** What was put in before this process started. Not on the main thread. */
    static synchronized void load(Context c) {
        // v0.2.2 audit: a temp file left behind by an interrupted take() (process killed between write and rename) is
        // removed here instead of staying in the files directory for good.
        final File leftover = new File(c.getFilesDir(), NEXT);
        if (leftover.exists()) leftover.delete();
        if (!stateLoaded) {
            stateLoaded = true;
            if (Link.prefs != null) {
                state = Link.prefs.getInt(STATE, Vrr.ENGINE_OK);
                final String d = Link.prefs.getString(STATE_DETAIL, "");
                stateDetail = d == null ? "" : d;
            }
        }
        final File f = file(c), o = old(c);
        if (pack != null) {
            // v0.3.1 audit: the file behind the engine in use can disappear (storage cleanup, a failed restore). Never
            // keep claiming in memory that an engine is in use while engine.dll is gone.
            if (!f.exists()) {
                pack = null;
                before = null;
                rememberState(c, Vrr.ENGINE_ABSENT, "");
                problem = stateMessage(Vrr.ENGINE_ABSENT, "");
                Link.prefs.edit().putBoolean("foreign", false).apply();
            }
            return;
        }
        if (!f.exists()) {
            if (o.exists()) {
                // v0.3.1: engine.dll gone while engine-before.dll is still there: an interrupted or failed restore.
                // Do not treat this as a clean built-in state.
                if (state != Vrr.ENGINE_ABSENT && state != Vrr.ENGINE_ROLLBACK_FAILED) rememberState(c, Vrr.ENGINE_ABSENT, "");
                problem = stateMessage(state, stateDetail);
            } else if (state != Vrr.ENGINE_OK) {
                // a persisted damaged / failed-rollback state stays visible until a new engine is put in
                problem = stateMessage(state, stateDetail);
            }
            return;
        }
        try {
            // v0.2.2 audit: read at most Pack.MAX bytes; Files.readAllBytes read a whole (possibly huge) file first and
            // checked the size only after it was all in memory.
            final Pack p = open(c, Pack.read(f, Pack.MAX));
            if (o.exists()) try {
                before = open(c, Pack.read(o, Pack.MAX));
            } catch (IOException e) {  // the app has overtaken this one
                o.delete();
            }
            pack = p;
            clearState(c);  // a sound engine.dll is in use again
        } catch (IOException e) {
            final boolean overtaken = e instanceof Pack.Overtaken;
            final boolean wasForeign = Link.prefs != null && Link.prefs.getBoolean("foreign", false);
            f.delete();
            o.delete();
            // v0.3.1 audit: the flag described the files just deleted; keeping it made a later official engine's load
            // failure claim that a custom engine had been taken out.
            Link.prefs.edit().putBoolean("foreign", false).apply();
            if (overtaken) {
                // an update of the app has overtaken it, as a rule: quiet, as before
                problem = "";
                clearState(c);
            } else {
                // v0.3.1 audit: a damaged or refused engine.dll used to vanish silently (the message appeared only
                // when the foreign flag happened to be set). Say it and keep the reason across restarts.
                rememberState(c, Vrr.ENGINE_CORRUPT, e.getMessage());
                problem = (wasForeign ? t("직접 만든 엔진을 뺐습니다. ", "The custom engine was taken out. ") : "")
                        + stateMessage(Vrr.ENGINE_CORRUPT, stateDetail);
            }
        }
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

    /** From the button: the engine offered. Not on the main thread. */
    static void fetch(Context c) {
        final News.Engine e = offer();
        if (e != null) take(c, e.number, () -> {
            // v0.2.2 audit: follow GitHub's redirects through Update.follow (allowlisted hosts only). Update.open
            // never follows one, and a release asset URL answers 302, so every engine download ended in "응답 302".
            final HttpURLConnection h = Update.follow(Update.RELEASES + "download/" + tag(e.number) + "/frame-interpolation.dll", 15000);
            try {
                if (h.getResponseCode() != 200) throw new IOException(t("엔진을 받지 못했습니다. 응답 ", "Could not download the engine. Response ") + h.getResponseCode());
                try (InputStream in = h.getInputStream()) {
                    return Pack.read(in, Pack.MAX);
                }
            } catch (java.net.SocketException | java.net.UnknownHostException | java.net.SocketTimeoutException | javax.net.ssl.SSLException x) {
                throw new IOException(t("엔진을 받지 못했습니다. 인터넷 연결을 확인하고 다시 누르세요.", "Could not download the engine. Check the internet connection and press again."));
            } finally {
                h.disconnect();
            }
        });
    }

    /** Puts in an engine, a DLL, if it is one of ours. Whatever is wrong with it leaves the one before in place. `want`: its number, 0 for any. */
    static void take(Context c, int want, java.util.concurrent.Callable<byte[]> from) {
        synchronized (Packs.class) {
            if (busy) return;
            busy = true;
        }
        problem = "";
        final File next = new File(c.getFilesDir(), NEXT);
        boolean restoreFailed = false;
        String restoreWhy = "";
        try {
            final Pack p = open(c, from.call());
            if (want != 0 && p.number != want) throw new IOException(t("받은 엔진의 번호가 다릅니다: ", "The engine has another number: ") + p.number);
            Files.write(next.toPath(), p.dll);
            synchronized (Packs.class) {
                final Pack was = pack;
                boolean movedOld = false;
                try {
                    if (was != null && !was.id.equals(p.id)) {
                        move(file(c), old(c));
                        movedOld = true;
                        before = was;
                    }
                    move(next, file(c));
                } catch (IOException | RuntimeException e) {
                    // v0.3.0 audit: if putting the new engine in place fails after the old one was moved aside, put
                    // the old engine file back now.
                    // v0.3.1 audit: moving file -> old replaced the earlier backup file, so that engine's file is
                    // gone; after a successful restore claim no previous engine (before used to point at a file
                    // that no longer exists). If the restore fails too, engine.dll is missing while engine-before
                    // still holds the old engine: never keep pack = was as if it were in use.
                    if (movedOld) {
                        try {
                            move(old(c), file(c));
                            before = null;
                        } catch (IOException restore) {
                            restoreFailed = true;
                            restoreWhy = clipMessage(restore.getMessage() != null ? restore.getMessage() : String.valueOf(restore));
                            before = null;
                            pack = null;
                            forget();
                        }
                    }
                    throw e;
                }
                forget();
                pack = p;
                clearState(c);  // a new engine is in place: an old damaged / failed-rollback state no longer applies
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
            if (next.exists()) next.delete();
        }
    }

    private static void move(File from, File to) throws IOException {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Back to the engine before, or to the one in the app. `why`: it kept stopping; "" if the user wants it so. */
    static void drop(Context c, String why) {
        synchronized (Packs.class) {
            final Pack was = pack, to = before;
            if (was == null) return;
            if (was.maker.isEmpty()) Link.prefs.edit().putInt(why.isEmpty() ? LEFT : FAILED, was.number).apply();
            pack = null;
            before = null;
            file(c).delete();
            boolean restoreFailed = false;
            String restoreWhy = "";
            if (to != null) {
                try {
                    move(old(c), file(c));
                    pack = to;
                } catch (IOException e) {  // then the one in the app
                    // v0.3.1 audit: this restore failure used to be silent whenever `why` was empty (the user's "go
                    // back" button, or custom engines off): the backup was deleted and the app quietly fell back
                    // to the built-in engine as if it had worked.
                    restoreFailed = true;
                    restoreWhy = clipMessage(e.getMessage() != null ? e.getMessage() : String.valueOf(e));
                    old(c).delete();
                }
            }
            if (restoreFailed) {
                rememberState(c, Vrr.ENGINE_ROLLBACK_FAILED, restoreWhy);
                problem = (why.isEmpty() ? "" : why + " ")
                        + t("직전 엔진을 되돌리지 못해 앱에 든 엔진으로 돌아왔습니다. ",
                        "Could not go back to the previous engine, so the one in the app is back. ") + restoreWhy;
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

    private Packs() {
    }
}
