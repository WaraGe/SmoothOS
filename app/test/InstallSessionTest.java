package dev.warage.smoothos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * v0.4.7: JVM test of the pure-Java PackageInstaller session boundary (InstallSession) that Update.hand() and
 * Update.Result now sit on. A fake installer runs the same steps as Update.hand / Result.onReceive (stored session id,
 * approval window, active/inactive sessions, abandon failing for one session, created id, broadcast delivery) so the
 * real rules are exercised end to end without Android:
 *   1. stale session cleanup: an inactive leftover, or an active session past the 10-minute approval window (or from a
 *      process that died in between), is abandoned one by one; only our active session inside the window blocks as
 *      "Installing."; a failing abandonSession does not stop the others;
 *   2. session id mismatch / forged broadcast: an id below 0 or different from the stored one changes nothing;
 *   3. PENDING_USER_ACTION: with the installer intent the stored id and busy reset stay for the final broadcast;
 *      without it the install fails (session cleared, approval window cleared, failure recorded);
 *   4. final statuses: success clears the failure text and records success, a user cancel records canceled and keeps
 *      the text, anything else (failure, blocked, invalid…) records the status and sets the install-failed text;
 *   5. usableApk bounds and an end-to-end sequence (hand -> pending -> success, forged broadcasts in between, then a
 *      second install after the window expired).
 */
public class InstallSessionTest {
    private static int checks;

    private static void is(Object got, Object want) {
        is(got, want, null);
    }

    private static void is(Object got, Object want, String what) {
        ++checks;
        if (got == null ? want != null : !got.equals(want))
            throw new AssertionError((what == null ? "" : what + ": ") + got + " instead of " + want);
    }

    private static void yes(boolean b, String what) {
        ++checks;
        if (!b) throw new AssertionError(what);
    }

    private static void no(boolean b, String what) {
        ++checks;
        if (b) throw new AssertionError(what);
    }

    private static final String PKG = "dev.warage.smoothos";
    private static final String OTHER = "com.example.other";

    private static InstallSession.Existing sx(int id, String pkg, boolean active) {
        return new InstallSession.Existing(id, pkg, active);
    }

    private static String ids(int[] a) {
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length; ++i) {
            if (i > 0) b.append(',');
            b.append(a[i]);
        }
        return b.toString();
    }

    /**
     * A fake PackageInstaller: the same state Update keeps (stored session id, approval window, busy) and the same
     * steps Update.hand() / Update.Result do around InstallSession.plan / receive. Abandoning an id in `throwOn`
     * throws, like a session that is already finished or being abandoned by the system.
     */
    private static final class Fake {
        final List<InstallSession.Existing> sessions = new ArrayList<>();
        final Set<Integer> throwOn = new HashSet<>();
        final List<Integer> abandoned = new ArrayList<>();
        int stored = -1;
        boolean waiting;
        boolean busy;
        boolean problemFailed;
        boolean problemCleared;
        boolean problemKept;
        String problem = "";
        int nextId = 100;
        int created = -1;
        int opens;
        int records;
        int recordStatus = InstallSession.NO_RECORD;
        String recordMessage = "";
        boolean blocked;

        void add(int id, String pkg, boolean active) {
            sessions.add(sx(id, pkg, active));
        }

        /** Update.hand()'s session part: plan -> clearStored / busy -> abandon each stale id -> create a new session. */
        boolean hand() {
            final InstallSession.Existing[] list = sessions.toArray(new InstallSession.Existing[0]);
            final InstallSession.Plan plan = InstallSession.plan(PKG, list, stored, waiting);
            if (plan.clearStored) stored = -1;
            if (plan.busy) {
                blocked = true;
                return false;
            }
            for (int old : plan.abandon) {
                try {
                    if (throwOn.contains(old)) throw new RuntimeException("session " + old + " is gone");
                    abandoned.add(old);
                    sessions.removeIf(e -> e != null && e.id == old);
                } catch (RuntimeException ignored) {
                    // Update keeps the same per-session try/catch: one failing abandon never stops the install
                }
            }
            created = nextId++;
            sessions.add(sx(created, PKG, true));
            stored = created;
            waiting = true;
            busy = true;
            return true;
        }

        /** Update.Result.onReceive's steps around InstallSession.receive. */
        void broadcast(int receivedId, int status, boolean hasNext, String message) {
            final InstallSession.Outcome o = InstallSession.receive(receivedId, stored, status, hasNext, message);
            if (!o.accepted) return;
            if (o.resetBusy) busy = false;
            if (o.pending) {
                if (o.openNext) {
                    ++opens;
                    return;
                }
                waiting = false;
                stored = -1;
                problem = "installer window could not be opened";
                problemFailed = true;
                ++records;
                recordStatus = UpdateHistory.INSTALL_FAILURE;
                recordMessage = problem;
                return;
            }
            stored = -1;
            waiting = false;
            ++records;
            recordStatus = o.recordStatus;
            recordMessage = o.recordMessage;
            problemKept = o.problem == InstallSession.PROBLEM_KEEP;
            problemCleared = o.problem == InstallSession.PROBLEM_CLEAR;
            problemFailed = o.problem == InstallSession.PROBLEM_FAILED;
            if (o.problem == InstallSession.PROBLEM_CLEAR) problem = "";
            else if (o.problem == InstallSession.PROBLEM_FAILED && message != null) problem = message;
        }
    }

    public static void main(String[] a) throws Exception {
        // 1) constants
        is(InstallSession.KEY, "updateSession", "the stored session id keeps its prefs key");
        is(InstallSession.APPROVAL_WINDOW_MS, 10 * 60 * 1000L, "the approval window is ten minutes");

        // 2) plan: stale session cleanup and the approval window
        InstallSession.Plan p = InstallSession.plan(PKG, new InstallSession.Existing[0], -1, false);
        no(p.busy, "no sessions and no stored id: nothing blocks");
        is(ids(p.abandon), "", "nothing to abandon");
        no(p.clearStored, "nothing to clear");

        // our active session inside the approval window blocks exactly as before
        p = InstallSession.plan(PKG, new InstallSession.Existing[]{sx(5, PKG, true)}, 5, true);
        yes(p.busy, "our active session inside the approval window blocks as Installing.");
        is(ids(p.abandon), "", "the busy session is not abandoned");
        no(p.clearStored, "the busy session keeps its stored id");

        // v0.4.7 fix: an active session whose approval window ran out is stale, abandoned, and no longer blocks forever
        p = InstallSession.plan(PKG, new InstallSession.Existing[]{sx(5, PKG, true)}, 5, false);
        no(p.busy, "an active session past the approval window no longer blocks the install");
        is(ids(p.abandon), "5", "the expired active session is abandoned");
        yes(p.clearStored, "the stored id of the expired session is cleared");

        // an active session whose id was never stored (the process died in between) is stale too
        p = InstallSession.plan(PKG, new InstallSession.Existing[]{sx(7, PKG, true)}, -1, false);
        no(p.busy, "an active session with no stored id does not block");
        is(ids(p.abandon), "7", "an active session with no stored id is abandoned");
        no(p.clearStored, "no stored id to clear");

        // stored id points at an inactive/finished leftover
        p = InstallSession.plan(PKG, new InstallSession.Existing[]{sx(5, PKG, false)}, 5, true);
        no(p.busy, "an inactive session never blocks");
        is(ids(p.abandon), "5", "an inactive leftover is abandoned");
        yes(p.clearStored, "its stored id is cleared");

        // the stored session is already gone from the list
        p = InstallSession.plan(PKG, new InstallSession.Existing[0], 5, true);
        no(p.busy, "a stored id with no session does not block");
        yes(p.clearStored, "a stored id that is already gone is cleared");

        // stored id is the busy one but another stale session exists as well
        p = InstallSession.plan(PKG, new InstallSession.Existing[]{sx(9, PKG, false), sx(5, PKG, true)}, 5, true);
        yes(p.busy, "the stored active session inside the window still blocks");
        is(ids(p.abandon), "9", "the other stale session is listed for cleanup");
        no(p.clearStored, "the busy stored id is kept while busy");

        // multiple stale sessions are all listed in order
        p = InstallSession.plan(PKG, new InstallSession.Existing[]{sx(1, PKG, false), sx(2, PKG, true), sx(3, PKG, false)}, 3, false);
        no(p.busy, "several stale sessions do not block");
        is(ids(p.abandon), "1,2,3", "every stale session of our package is abandoned in order");
        yes(p.clearStored, "the stored id among them is cleared");

        // another package's session is never touched (getMySessions only returns ours, but the rule stays strict)
        p = InstallSession.plan(PKG, new InstallSession.Existing[]{sx(4, OTHER, true), sx(6, PKG, false)}, 4, true);
        no(p.busy, "another package's active session is ignored");
        is(ids(p.abandon), "6", "another package's session is not abandoned");
        yes(p.clearStored, "our stored id 4 is not in our sessions, so it is cleared");

        // null tolerance
        p = InstallSession.plan(PKG, null, 5, true);
        yes(p.clearStored, "null session list still clears a stored id");
        is(ids(p.abandon), "", "null session list abandons nothing");
        p = InstallSession.plan(null, new InstallSession.Existing[]{sx(5, PKG, true)}, 5, true);
        no(p.busy, "a null package name ignores every session");
        is(ids(p.abandon), "", "a null package name abandons nothing");
        p = InstallSession.plan(PKG, new InstallSession.Existing[]{null, sx(5, PKG, false)}, 5, false);
        is(ids(p.abandon), "5", "a null entry is skipped");

        // 3) receive: session id mismatch and forged broadcasts
        InstallSession.Outcome o = InstallSession.receive(4, 5, UpdateHistory.INSTALL_SUCCESS, false, "");
        no(o.accepted, "an id different from the stored session id is ignored");
        no(o.clearStored || o.clearWaiting || o.resetBusy, "an ignored broadcast changes nothing");
        is(o.recordStatus, InstallSession.NO_RECORD, "an ignored broadcast records nothing");
        no(InstallSession.receive(-1, 5, UpdateHistory.INSTALL_SUCCESS, false, "").accepted, "a missing id is ignored");
        no(InstallSession.receive(5, -1, UpdateHistory.INSTALL_SUCCESS, false, "").accepted, "no stored session ignores every broadcast");
        no(InstallSession.receive(0, 5, UpdateHistory.INSTALL_SUCCESS, false, "").accepted, "id 0 is not the stored session id");
yes(InstallSession.receive(0, 0, UpdateHistory.INSTALL_SUCCESS, false, "").accepted, "session id 0 is a valid stored id");
        o = InstallSession.receive(5, 5, UpdateHistory.INSTALL_PENDING, true, null);
        yes(o.accepted, "the stored id is accepted");

        // PENDING_USER_ACTION with the installer activity: keep the stored id and restart the window
        yes(o.pending && o.openNext, "a pending action with the installer intent opens it");
        no(o.clearStored, "the stored session id stays for the final broadcast");
        no(o.clearWaiting, "the approval window is restarted by the caller, not cleared");
        yes(o.resetBusy, "busy is reset while the user decides");
        is(o.recordStatus, InstallSession.NO_RECORD, "a pending action records no install result yet");
        is(o.problem, InstallSession.PROBLEM_KEEP, "a pending action leaves the problem text alone");

        // PENDING_USER_ACTION without the installer activity: the install failed
        o = InstallSession.receive(5, 5, UpdateHistory.INSTALL_PENDING, false, null);
        yes(o.accepted && o.pending && !o.openNext, "a pending action without the intent cannot open the installer");
        yes(o.clearStored && o.clearWaiting && o.resetBusy, "the failed pending action clears the session, window and busy");
        is(o.recordStatus, UpdateHistory.INSTALL_FAILURE, "the failed pending action records an install failure");
        is(o.problem, InstallSession.PROBLEM_FAILED, "the failed pending action sets the install-failed text");

        // final success: clear everything, record success with no message, clear the problem text
        o = InstallSession.receive(5, 5, UpdateHistory.INSTALL_SUCCESS, false, "ignored message");
        yes(o.accepted && !o.pending, "a final status is accepted");
        yes(o.clearStored && o.clearWaiting && o.resetBusy, "a final status clears the session, window and busy");
        is(o.recordStatus, UpdateHistory.INSTALL_SUCCESS, "the success status is recorded");
        is(o.recordMessage, "", "a success records no message");
        is(o.problem, InstallSession.PROBLEM_CLEAR, "a success clears the problem text");

        // user cancel: recorded as canceled, the problem text is left alone
        o = InstallSession.receive(5, 5, UpdateHistory.INSTALL_ABORTED, false, "user pressed cancel");
        is(o.recordStatus, UpdateHistory.INSTALL_ABORTED, "the cancel status is recorded");
        is(o.problem, InstallSession.PROBLEM_KEEP, "a user cancel leaves the problem text as it was");
        is(o.recordMessage, "user pressed cancel", "the cancel status message is carried for sanitizing");
        yes(o.clearStored && o.clearWaiting && o.resetBusy, "a cancel clears the session state too");

        // failure, blocked and other failure codes: recorded with the message and the install-failed text
        o = InstallSession.receive(5, 5, UpdateHistory.INSTALL_FAILURE, false, "INSTALL_FAILED_OLDER_SDK");
        is(o.recordStatus, UpdateHistory.INSTALL_FAILURE);
        is(o.recordMessage, "INSTALL_FAILED_OLDER_SDK", "the failure message is carried");
        is(o.problem, InstallSession.PROBLEM_FAILED, "a failure sets the install-failed text");
        o = InstallSession.receive(5, 5, UpdateHistory.INSTALL_BLOCKED, false, "blocked by admin");
        is(o.recordStatus, UpdateHistory.INSTALL_BLOCKED, "a policy refusal is recorded with its own code");
        is(o.problem, InstallSession.PROBLEM_FAILED, "a policy refusal sets the install-failed text");
        o = InstallSession.receive(5, 5, 4, false, "INSTALL_FAILED_INVALID_APK");
        is(o.recordStatus, 4, "another failure code is recorded unchanged (shown as install failed)");
        is(o.problem, InstallSession.PROBLEM_FAILED, "another failure code sets the install-failed text");
        o = InstallSession.receive(5, 5, UpdateHistory.INSTALL_FAILURE, false, null);
        is(o.recordMessage, "", "a null message is recorded as empty");

        // 4) usableApk bounds
        no(InstallSession.usableApk(0L), "an empty APK is refused");
        no(InstallSession.usableApk(-1L), "a negative size is refused");
        no(InstallSession.usableApk(Vrr.MAX_APK_BYTES + 1L), "an APK over the shared bound is refused");
        yes(InstallSession.usableApk(1L), "one byte is a usable file (PackageInstaller then decides)");
        yes(InstallSession.usableApk(Vrr.MAX_APK_BYTES), "the shared bound itself is accepted");

        // 5) end to end through the fake installer
        Fake f = new Fake();
        yes(f.hand(), "a clean hand() opens a session");
        is(f.created, 100, "the first created session id");
        is(f.stored, 100, "the new session id is stored for the result broadcast");
        yes(f.waiting && f.busy, "the approval window starts and busy stays until the result");

        // a forged broadcast with another id changes nothing
        f.broadcast(99, UpdateHistory.INSTALL_SUCCESS, false, "");
        is(f.stored, 100, "a forged success with id 99 does not clear the stored session");
        is(f.records, 0, "a forged broadcast records nothing");
        is(f.opens, 0, "a forged pending action opens nothing");
        no(f.problemCleared, "a forged success does not clear the problem text");

        // the real pending user action opens the installer and keeps the stored id
        f.broadcast(100, UpdateHistory.INSTALL_PENDING, true, "");
        is(f.opens, 1, "the pending action opens the installer activity once");
        is(f.stored, 100, "the stored id stays while the installer dialog is open");
        no(f.busy, "busy is false while the user decides");

        // the final success of the same session
        f.broadcast(100, UpdateHistory.INSTALL_SUCCESS, false, "");
        is(f.records, 1, "the final success is recorded");
        is(f.recordStatus, UpdateHistory.INSTALL_SUCCESS);
        is(f.stored, -1, "the stored id is cleared after the final status");
        no(f.waiting, "the approval window is cleared");
        yes(f.problemCleared, "the success clears the problem text");

        // a late duplicate of the same final broadcast is ignored (the stored id is gone)
        f.broadcast(100, UpdateHistory.INSTALL_SUCCESS, false, "");
        is(f.records, 1, "a late duplicate broadcast is ignored");

        // second install: the user opened the dialog and never answered; the process restarted (waiting=false).
        // Before v0.4.7 the active session 100/101 blocked every later install forever.
        yes(f.hand(), "the second hand() creates session 101");
        is(f.created, 101);
        f.sessions.add(sx(102, PKG, true));  // a leftover active session from a dead run, not stored
        f.waiting = false;                   // the approval window ran out / process restarted
        f.stored = 101;
        f.blocked = false;
        yes(f.hand(), "after the approval window ran out a new install is not blocked");
        is(f.created, 102, "a new session 102 is created");
        yes(f.abandoned.contains(101) && f.abandoned.contains(102), "both the expired stored session and the unknown active leftover are abandoned: " + f.abandoned);

        // one abandonSession that throws does not stop the next stale session from being abandoned
        Fake g = new Fake();
        g.add(7, PKG, false);
        g.add(8, PKG, true);
        g.throwOn.add(7);
        yes(g.hand(), "an abandon failure on an older session does not stop the install");
        is(g.created, 100, "the session is still created after one abandon failed");
        yes(g.abandoned.contains(8), "the next stale session (8) was still abandoned after 7 threw");
        no(g.abandoned.contains(7), "the throwing session (7) was not abandoned");
        is(g.stored, 100, "the created session id is stored");

        // busy inside the approval window refuses before abandoning or creating anything
        Fake h = new Fake();
        h.add(50, PKG, true);
        h.add(51, PKG, false);
        h.stored = 50;
        h.waiting = true;
        no(h.hand(), "our active session inside the approval window refuses a new hand()");
        yes(h.blocked, "the refusal is the Installing. state");
        is(h.created, -1, "no session is created while the dialog is open");
        is(h.abandoned.size(), 0, "nothing is abandoned while busy");
        is(h.stored, 50, "the stored session id of the open dialog stays");

        // pending without the installer intent ends as a failure
        Fake k = new Fake();
        yes(k.hand(), "a third fake hand() creates its session");
        k.broadcast(k.created, UpdateHistory.INSTALL_PENDING, false, null);
        is(k.records, 1, "the pending action without an intent records an install failure");
        is(k.recordStatus, UpdateHistory.INSTALL_FAILURE);
        is(k.stored, -1, "its session id is cleared");
        no(k.waiting, "its approval window is cleared");
        yes(k.problemFailed, "the problem text is set to the install-failed form");

        // the real Update / UpdateFeed / MainActivity source contracts (tools/test.sh runs from the repository root)
        final java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
        final String upd = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/Update.java")), cs);
        yes(upd.contains("InstallSession.plan(Broker.PKG, list, storedId, waiting())") && upd.contains("InstallSession.receive(id, sp.getInt(SESSION, -1), s, next != null, msg)")
                && upd.contains("if (plan.busy) throw new IOException") && upd.contains("all.abandonSession(old);")
                && upd.contains("if (!InstallSession.usableApk(size))") && upd.contains("private static boolean hand(Context c, File file)"),
                "v0.4.7 Update: hand()/Result use InstallSession.plan / receive and refuse an unusable APK");
        yes(upd.contains("UpdateFeed.dropUnusableApk(UpdateFeed.DISK_FS, apk, new File(dir, UpdateFeed.prevName(v)))")
                && upd.contains("throw new IOException(prep.why == null || prep.why.isEmpty() ? \"download\" : prep.why)")
                && upd.contains("problem = UpdateHistory.downloadProblem(why);"),
                "v0.4.7/v0.4.9 Update: hand() failure keeps .prev via dropUnusableApk and a full volume goes through the classified download problem");
        final String feed = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/UpdateFeed.java")), cs);
        yes(feed.contains("interface Space") && feed.contains("static final Space DISK_SPACE") && feed.contains("static boolean isSpace(String why)")
                && feed.contains("static boolean noSpace(Throwable e)") && feed.contains("static boolean dropUnusableApk(Fs fs, File apk, File prev)")
                && feed.contains("d.why = \"empty\"") && feed.contains("if (isSpace(one.why)) break;"),
                "v0.4.7 UpdateFeed: Space seam, empty reply refusal, ENOSPC classification, retry stop and dropUnusableApk");
        final String main = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/MainActivity.java")), cs);
        yes(main.contains("Vrr.weakRunnable(this, a -> !a.isFinishing() && !a.isDestroyed(), work)")
                && main.contains("Update.check(this, onActivity(MainActivity::refresh))")
                && main.contains("Update.check(this, onActivity(MainActivity::afterLaunchUpdateCheck))")
                && !main.contains("Update.check(this, this::refresh)")
                && main.contains("UpdateHistory.reasonText(Update.why)"),
                "v0.4.7 MainActivity: Update.check callbacks are weakly bound and offline reasons are polished");

        System.out.println("install session ok (" + checks + " checks)");
    }
}
