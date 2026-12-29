package dev.warage.smoothos;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.4.7: the PackageInstaller session rules of {@code Update.hand()} and {@code Update.Result} pulled out of the
 * Android code into pure Java, so the JVM holds every boundary with a fake installer:
 *  - {@link #plan}: which of this app's existing sessions to abandon before a new one is created (stale leftovers of
 *    an earlier run, a session whose approval window ran out while the process was dead) and whether an active
 *    session inside the approval window really blocks a new install ("Installing.");
 *  - {@link #receive}: what one result broadcast means — a session id that is not the stored one (stale or forged)
 *    is ignored, PENDING_USER_ACTION with the installer activity keeps the stored session id for the final
 *    broadcast, PENDING_USER_ACTION without an activity fails the install, and a final status always clears the
 *    stored id, the approval window and the busy flag and says which install result to record.
 * {@code Update.hand()} keeps only the PackageInstaller calls; {@code InstallSessionTest} pins every branch.
 */
final class InstallSession {
    /** The settings key Update used for the session id waiting for the user (same key as before v0.4.7). */
    static final String KEY = "updateSession";
    /** How long the user's approval window (the installer dialog) is trusted for our active session. */
    static final long APPROVAL_WINDOW_MS = 10 * 60 * 1000L;
    /** No install result to record: PENDING_USER_ACTION keeps the previous result until a final status arrives. */
    static final int NO_RECORD = Integer.MIN_VALUE;
    /** Outcome.problem values: keep the current failure text / clear it on success / set the install-failed text. */
    static final int PROBLEM_KEEP = 0, PROBLEM_CLEAR = 1, PROBLEM_FAILED = 2;

    /** One PackageInstaller session as far as the decision needs it. */
    static final class Existing {
        final int id;
        final String pkg;
        final boolean active;

        Existing(int id, String pkg, boolean active) {
            this.id = id;
            this.pkg = pkg == null ? "" : pkg;
            this.active = active;
        }
    }

    /** What hand() does with the sessions PackageInstaller reports for this app. */
    static final class Plan {
        /** An active session of ours inside the approval window (the user is looking at it): refuse "Installing.". */
        boolean busy;
        /** Stale sessions of ours to abandon; each id is abandoned in its own try/catch by the caller. */
        int[] abandon = new int[0];
        /** The stored session id is no longer the busy session (gone, finished, or outside the window): remove it. */
        boolean clearStored;
    }

    /**
     * v0.4.7: decides what to do with this app's existing sessions before creating a new one. A session is "busy"
     * only when it is active, its id is the one stored in prefs, and the approval window is still running
     * (`waiting`). Every other session of our package — an inactive/finished leftover, an active session whose
     * window ran out or whose id was never stored (the process died in between) — is stale and goes to `abandon`.
     * Before v0.4.7 any active session blocked every later install with "Installing." forever. Sessions of another
     * package and null entries are ignored.
     */
    static Plan plan(String ourPkg, Existing[] sessions, int storedId, boolean waiting) {
        final Plan p = new Plan();
        final List<Integer> stale = new ArrayList<>();
        boolean storedSeen = false;
        if (sessions != null && ourPkg != null) {
            for (Existing s : sessions) {
                if (s == null || !ourPkg.equals(s.pkg)) continue;
                final boolean ours = s.id >= 0 && s.id == storedId;
                if (ours) storedSeen = true;
                if (s.active && ours && waiting) {
                    p.busy = true;
                    continue;
                }
                stale.add(s.id);
                if (ours) p.clearStored = true;
            }
        }
        if (storedId >= 0 && !storedSeen) p.clearStored = true;  // the stored session is already gone
        p.abandon = new int[stale.size()];
        for (int i = 0; i < p.abandon.length; ++i) p.abandon[i] = stale.get(i);
        return p;
    }

    /** What Update.Result.onReceive does with one broadcast. */
    static final class Outcome {
        /** false: the id is missing or is not the stored session id (stale or forged broadcast) — ignore it. */
        boolean accepted;
        /** STATUS_PENDING_USER_ACTION. */
        boolean pending;
        /** Start the installer activity carried in EXTRA_INTENT and restart the approval window. */
        boolean openNext;
        /** Remove the stored session id. */
        boolean clearStored;
        /** Forget the approval window (waitingUntil = 0). */
        boolean clearWaiting;
        /** busy = false, progress = -1. */
        boolean resetBusy;
        /** PackageInstaller status to record as the install result, or NO_RECORD. */
        int recordStatus = NO_RECORD;
        /** Status message for the recorded result ("" when there is none or it is a success). */
        String recordMessage = "";
        /** PROBLEM_KEEP / PROBLEM_CLEAR / PROBLEM_FAILED for Update.problem. */
        int problem = PROBLEM_KEEP;
    }

    /**
     * v0.4.7: the decision for one result broadcast. An id that is below 0 or differs from the stored session id is
     * ignored (the receiver is not exported; a stale or made-up broadcast must not change our state). A pending user
     * action with the installer activity keeps the stored id until the final broadcast; without it the install
     * failed (the installer window could not be opened). Every final status clears the stored id, the approval
     * window and the busy flag, and records the status — success clears the problem text, a user cancel leaves it,
     * anything else sets the install-failed text.
     */
    static Outcome receive(int receivedId, int storedId, int status, boolean hasNext, String message) {
        final Outcome o = new Outcome();
        if (receivedId < 0 || storedId < 0 || receivedId != storedId) return o;
        o.accepted = true;
        o.resetBusy = true;
        if (status == UpdateHistory.INSTALL_PENDING) {
            o.pending = true;
            if (hasNext) {
                o.openNext = true;
            } else {
                o.clearStored = true;
                o.clearWaiting = true;
                o.recordStatus = UpdateHistory.INSTALL_FAILURE;
                o.problem = PROBLEM_FAILED;
            }
            return o;
        }
        o.clearStored = true;
        o.clearWaiting = true;
        o.recordStatus = status;
        o.recordMessage = status == UpdateHistory.INSTALL_SUCCESS || message == null ? "" : message;
        if (status == UpdateHistory.INSTALL_SUCCESS) o.problem = PROBLEM_CLEAR;
        else if (status == UpdateHistory.INSTALL_ABORTED) o.problem = PROBLEM_KEEP;
        else o.problem = PROBLEM_FAILED;
        return o;
    }

    /** v0.4.7: an APK to hand to PackageInstaller must be a non-empty file no larger than the shared bound. */
    static boolean usableApk(long bytes) {
        return bytes > 0L && bytes <= Vrr.MAX_APK_BYTES;
    }

    private InstallSession() {
    }
}
