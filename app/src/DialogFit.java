package dev.warage.smoothos;

/**
 * Pure-Java dialog height budget helpers (v0.6.2, NextStop v0.1.39 · PayCal v0.6.7 · PadCTS v1.3.22 parity) so the
 * JVM tests pin every boundary:
 *  - {@link #budgetPx(int)} — the 85 % of the screen height a dialog box may take;
 *  - {@link #chromeHeightPx(int, int)} — the fixed part of the dialog (top/bottom padding + title + button column);
 *  - {@link #scrollMaxHeightPx(int, int, int)} — the room left for the scrolling body inside the budget, with a
 *    {@link #MIN_SCROLL_DP} floor when the fixed part alone leaves nothing;
 *  - {@link #boxCapPx(int, int, int)} — the box height cap: {@code max(budget, chrome + scrollMax)}. When five or six
 *    buttons stack in one column (the [기록 요약] dialog) and the fixed part plus the minimum scroll body is taller
 *    than the 85 % budget, cutting the box at the budget would push the bottom button off the screen — the box is
 *    then allowed to grow to chrome + scrollMax so every button stays reachable and only the body scrolls.
 */
final class DialogFit {
    /** v0.6.2: the least scroll-body height (dp) kept when the fixed part uses the whole budget. */
    static final int MIN_SCROLL_DP = 72;
    /** v0.6.2: the share of the screen height a dialog box may take. */
    static final float BUDGET_FRACTION = 0.85f;

    private DialogFit() {
    }

    /** v0.6.2: the dialog height budget in px — 85 % of the screen height (rounded, clamped to int). */
    static int budgetPx(int screenHeightPx) {
        final long h = Math.max(0, screenHeightPx);
        final long v = Math.round(h * (double) BUDGET_FRACTION);
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, v));
    }

    /** v0.6.2: fixed dialog height (px) = padding + title + button column; negatives count as 0, saturates at int. */
    static int chromeHeightPx(int paddingTopBottomPx, int fixedChildrenPx) {
        final long p = Math.max(0, paddingTopBottomPx);
        final long c = Math.max(0, fixedChildrenPx);
        return (int) Math.min(Integer.MAX_VALUE, p + c);
    }

    /**
     * v0.6.2: the highest the scrolling body may be (px). The room left after the fixed part when it is positive,
     * else {@code minScrollPx} (the {@link #MIN_SCROLL_DP} floor) so the body never collapses to 0 px.
     */
    static int scrollMaxHeightPx(int budgetPx, int chromeHeightPx, int minScrollPx) {
        final long room = (long) Math.max(0, budgetPx) - Math.max(0, chromeHeightPx);
        final long out = room > 0 ? room : Math.max(0, minScrollPx);
        return (int) Math.min(Integer.MAX_VALUE, out);
    }

    /**
     * v0.6.2: the box height cap (px) = max(measureCapPx, chrome + scrollMax). A 5–6 button column whose fixed part
     * plus the minimum scroll body exceeds the 85 % budget keeps its bottom button on screen; a short body still
     * stops at its natural height.
     */
    static int boxCapPx(int measureCapPx, int chromePx, int scrollMaxPx) {
        final long need = (long) Math.max(0, chromePx) + Math.max(0, scrollMaxPx);
        final long cap = Math.max(0, measureCapPx);
        return (int) Math.min(Integer.MAX_VALUE, Math.max(cap, need));
    }
}
