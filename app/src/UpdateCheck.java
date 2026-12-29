package dev.warage.smoothos;

/**
 * v0.4.8: the pure-Java decisions of {@code Update.check} — the time budget of one update check and the bounded
 * queue of callbacks waiting for a check that is already running. No Android imports, so VrrTest pins every boundary:
 *
 *  - <b>Time budget:</b> the check runs a first attempt (5 s), pauses 1 s and retries (10 s) inside one total cap of
 *    {@link #TOTAL_MS}. Before, the `wait` of each request was a per-hop timeout of the redirect loop, so a 5-hop
 *    release API request could take 5 × (connect + read): up to ~50 s for the first attempt and ~151 s for the whole
 *    check on a black-holed network. Now the deadline is passed into {@code Redirects.follow}/{@code UpdateFeed} (see
 *    {@code Redirects.hopTimeout}) so the total is really bounded.
 *  - <b>Bounded callback queue:</b> callers that arrive while a check is running (the two check buttons, the launch
 *    popup, a recreated Activity) are queued. Before, the queue was a chained lambda (`prev` captured by the next),
 *    so N callers built an N-deep recursive chain that could StackOverflowError when it ran, and nothing bounded N.
 *    Now the queue is a small array capped at {@link #MAX_QUEUED_CALLBACKS}: when it is full the OLDEST waiting
 *    callback is dropped so the newest one — which reflects the current screen — still runs, and {@link #runAll}
 *    runs the chain iteratively with each callback isolated in its own try/catch.
 */
final class UpdateCheck {
    /** The wait of the first release API attempt (same as the old Update.check). */
    static final int FIRST_WAIT_MS = 5000;
    /** The pause before the retry (same as the old Update.check). */
    static final int RETRY_PAUSE_MS = 1000;
    /** The wait of the second attempt (same as the old Update.check). */
    static final int RETRY_WAIT_MS = 10000;
    /** v0.4.8: the hard total wall-clock cap of one check — first wait + pause + retry wait (16 s). */
    static final int TOTAL_MS = FIRST_WAIT_MS + RETRY_PAUSE_MS + RETRY_WAIT_MS;
    /** v0.4.8: the most callbacks a running check holds; a newer caller pushes out the oldest one. */
    static final int MAX_QUEUED_CALLBACKS = 4;

    /** v0.4.8: the monotonic deadline of a check started at `startNanos` (clamped so the addition can never overflow). */
    static long deadline(long startNanos) {
        final long add = TOTAL_MS * 1_000_000L;
        return startNanos > Long.MAX_VALUE - add ? Long.MAX_VALUE : startNanos + add;
    }

    /** v0.4.8: the milliseconds left until `deadlineNanos` at `nowNanos` (0 when spent; never negative). */
    static long remainingMs(long deadlineNanos, long nowNanos) {
        return remainingNanos(deadlineNanos, nowNanos) / 1_000_000L;
    }

    /**
     * v0.5.2 (PadCTS v1.3.12 · PadRemote v0.1.29 · PadFont v1.3.9 cross-patch): the nanoseconds left until
     * `deadlineNanos` at `nowNanos` (0 when spent; never negative), safe against subtraction overflow: a deadline and
     * a clock on opposite sides of the long range are compared directly instead of trusting the wrapped difference.
     */
    static long remainingNanos(long deadlineNanos, long nowNanos) {
        if (deadlineNanos == Long.MAX_VALUE) return Long.MAX_VALUE;
        final long left = deadlineNanos - nowNanos;
        if (((deadlineNanos ^ nowNanos) & (deadlineNanos ^ left)) < 0) {
            return deadlineNanos > nowNanos ? Long.MAX_VALUE : 0L;
        }
        return left <= 0L ? 0L : left;
    }

    /**
     * v0.5.2: whether `deadlineNanos` has truly passed at `nowNanos`, judged to the nanosecond (the old check went
     * through the millisecond-truncated remainingMs, so 1 ns before the deadline already counted as expired).
     * {@link Redirects#NO_DEADLINE} (= Long.MAX_VALUE) is never expired; the subtraction is overflow-guarded.
     */
    static boolean expired(long deadlineNanos, long nowNanos) {
        if (deadlineNanos == Long.MAX_VALUE) return false;
        return remainingNanos(deadlineNanos, nowNanos) == 0L;
    }

    /** v0.4.8: whether a retry attempt is worth starting after the pause — only while the budget outlives the pause. */
    static boolean canRetry(long remainingMs) {
        return remainingMs > RETRY_PAUSE_MS;
    }

    /**
     * v0.4.8: queues `next` behind a running check. Null is ignored; the array is never longer than
     * {@link #MAX_QUEUED_CALLBACKS} — when it is full the oldest waiting callback is dropped and the new one is
     * appended, so repeated taps or a recreated Activity can never accumulate callbacks without bound.
     */
    static Runnable[] enqueue(Runnable[] queue, Runnable next) {
        if (next == null) return queue == null ? new Runnable[0] : queue;
        final int n = queue == null ? 0 : queue.length;
        if (n < MAX_QUEUED_CALLBACKS) {
            final Runnable[] out = new Runnable[n + 1];
            if (n > 0) System.arraycopy(queue, 0, out, 0, n);
            out[n] = next;
            return out;
        }
        final Runnable[] out = new Runnable[MAX_QUEUED_CALLBACKS];
        System.arraycopy(queue, MAX_QUEUED_CALLBACKS == 1 ? 0 : 1, out, 0, MAX_QUEUED_CALLBACKS - 1);
        out[MAX_QUEUED_CALLBACKS - 1] = next;
        return out;
    }

    /**
     * v0.4.8: runs the finished check's own callback and then each queued callback in order (oldest first), each one
     * inside its own try/catch so one throwing callback never blocks the next. Iterative — no recursive lambda chain.
     */
    static void runAll(Runnable done, Runnable[] queued) {
        runOne(done);
        if (queued == null) return;
        for (Runnable r : queued) runOne(r);
    }

    private static void runOne(Runnable r) {
        if (r == null) return;
        try {
            r.run();
        } catch (RuntimeException | Error ignored) {
            // v0.4.6/0.4.8: one failing callback never blocks the remaining queued callbacks
        }
    }

    private UpdateCheck() {
    }
}
