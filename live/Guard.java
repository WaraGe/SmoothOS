package dev.warage.smoothos;

/**
 * v0.3.4: pure decisions of the protected-window guard thread (Live.guard), so VrrTest can run them on the JVM.
 * Live.guard polls a tiny capture and stays out of the way while a protected window is in front. A check that went
 * through resets the failure count; a null answer or an exception counts as one failure, and the guard gives up
 * after five consecutive failures (LIMIT) instead of protecting nothing without saying so.
 */
public final class Guard {
    public static final int LIMIT = 5;

    private Guard() {
    }

    /** The next count of consecutive failed checks. A negative or huge count is handled safely. */
    public static int failCount(int fails, boolean ok) {
        if (ok) return 0;
        if (fails < 0 || fails == Integer.MAX_VALUE) return LIMIT;
        return Math.min(LIMIT, fails + 1);
    }

    /** True once five checks in a row failed and the guard thread stops with its reason. */
    public static boolean givesUp(int fails) {
        return fails >= LIMIT;
    }
}
