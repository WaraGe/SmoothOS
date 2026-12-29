package dev.warage.smoothos;

/**
 * v0.3.4: pure geometry and motion rules of the UI (the liquid-glass floating tab bar, the concentric corner formula,
 * the 4 dp spacing grid, the room a page keeps under the bar) so VrrTest can check them on the JVM without Android.
 *
 * The UI/UX formulas applied across the app (from the @leem0gi reels, principles only):
 * 1. concentric corners: inner radius = outer radius - padding (bar 28 - 4 = 24; panel 32 - 16 = 16; segment track
 *    20 - 4 = 16), 2. one or two elevation levels (panel 2 dp, floating bar 6 dp), 3. one filled primary CTA per
 *    surface, 4. one line-icon set (24 dp grid, 4 dp keyline padding, 1.5 dp stroke, round caps), 5. spacing only
 *    on the 8 / 16 / 24 dp scale: 8 dp inside a group, 24 dp between groups and sections, one left alignment
 *    axis, every button at least 48 x 48 dp and 8 dp apart from the next. Capsule and chip inner padding (4 dp)
 *    and the 32 dp panel radius are the only micro exceptions.
 */
final class Glass {
    /** v0.3.4 spacing scale: 8 dp inside a group, 16 dp for a larger group, 24 dp between groups and sections. */
    static final int GRID = 8, GAP_IN = 8, GAP_OUT = 24, GAP_GROUP = 16;

    // Floating capsule tab bar: outer 28 dp - padding 4 dp = 24 dp inner selection pill (exact concentric formula).
    static final int BAR_RADIUS = 28, BAR_PAD = 4, BAR_PILL = 24, BAR_HEIGHT = 56, BAR_MARGIN = 16, BAR_GAP = 8;
    static final int BAR_SLOT = 48;  // the inner pill's height (56 - 2 * 4)

    // Cards/panels and segments: panel 32 - padding 16 = 16 inner radius; track 20 - padding 4 = 16 chip radius.
    static final int PANEL_RADIUS = 32, PANEL_PAD = 16, TRACK_RADIUS = 20, TRACK_PAD = 4, PILL_RADIUS = 16;
    static final int ELEVATION_1_DP = 2, ELEVATION_2_DP = 6;

    // Icons: one set, 24 dp grid with 4 dp keyline padding, 1.5 dp stroke.
    static final int ICON_GRID_DP = 24, ICON_PAD_DP = 4;
    static final float ICON_STROKE_DP = 1.5f;

    // v0.3.5: clear crystal glass tab bar (same formula as PayCal v0.4.2 / PadGuard v0.2.3). No frosted blur
    // (RenderEffect is never used) and no opaque inverted pill: the outer capsule and the selection pill are both
    // translucent glass with a specular rim and a top lens highlight. The alpha LinearGradients are confined to those
    // rim/lens paints of the bar; the rest of the app stays 100 % gradient-free.
    static final float GRAB_SCALE = 1.07f;            // v0.3.5: 1.07x (within the 1.06..1.08 window)
    static final float GRAB_SCALE_MIN = 1.06f, GRAB_SCALE_MAX = 1.08f;
    static final int CRYSTAL_PERCENT = 50;            // middle of the 0..100 % transparency range (same default as PayCal)
    static final float SPECULAR_RIM_DP = 1.5f;        // outer capsule rim
    static final float PILL_RIM_DP = 1.25f;           // selection pill rim
    static final int CAPSULE_LIGHT_ALPHA_MIN = 56, CAPSULE_LIGHT_ALPHA_MAX = 89;  // white 0.22..0.35 (light)
    static final int CAPSULE_DARK_ALPHA_MIN = 20, CAPSULE_DARK_ALPHA_MAX = 36;    // white 0.08..0.14 (dark)
    static final int PILL_LIGHT_ALPHA_MIN = 23, PILL_LIGHT_ALPHA_MAX = 36;        // black 0.09..0.14 (light)
    static final int PILL_DARK_ALPHA_MIN = 46, PILL_DARK_ALPHA_MAX = 66;          // white 0.18..0.26 (dark)
    static final int SELECTED_INK_LIGHT = 0xFF111111, SELECTED_INK_DARK = 0xFFFFFFFF;
    static final int UNSELECTED_ALPHA = 141;          // 55 % of the selected ink
    // 1 dp capsule hairline and the rim / lens highlight colours (alpha gradients only on the bar).
    static final int CAPSULE_BORDER_LIGHT = 0x3D14202C, CAPSULE_BORDER_DARK = 0x59E7EBF0;
    static final int PILL_BORDER_LIGHT = 0xB3FFFFFF, PILL_BORDER_DARK = 0xCCFFFFFF;
    static final int RIM_LIGHT_TOP = 0xD9FFFFFF, RIM_LIGHT_MID = 0x1AFFFFFF, RIM_LIGHT_BOTTOM = 0x80FFFFFF;
    static final int RIM_DARK_TOP = 0xB3FFFFFF, RIM_DARK_MID = 0x1FFFFFFF, RIM_DARK_BOTTOM = 0x59FFFFFF;
    static final int LENS_LIGHT_TOP = 0x59FFFFFF, LENS_DARK_TOP = 0x40FFFFFF;
    static final int PILL_RIM_LIGHT_TOP = 0xCCFFFFFF, PILL_RIM_LIGHT_MID = 0x22FFFFFF, PILL_RIM_LIGHT_BOTTOM = 0x99FFFFFF;
    static final int PILL_RIM_DARK_TOP = 0xFFFFFFFF, PILL_RIM_DARK_MID = 0x40FFFFFF, PILL_RIM_DARK_BOTTOM = 0xCCFFFFFF;
    static final int PILL_LENS_LIGHT_TOP = 0x66FFFFFF, PILL_LENS_DARK_TOP = 0x80FFFFFF;

    // v0.3.9 (cross-patch with PadCTS v1.2.8 / PadGuard v0.2.5): the readable content width cap in landscape.
    static final int READABLE_WIDTH_DP = 960;

    // v0.3.5 hero typography (Nothing OS / iOS Settings style): the status fills the top, 40..44 sp bold tabular-nums.
    static final float HERO_SP = 42f, HERO_MIN_SP = 40f, HERO_MAX_SP = 44f;
    static final float HERO_LETTER_SPACING = -0.02f;
    static final String TABULAR_FEATURES = "tnum";
    static final float STATE_SP = 17f, SUMMARY_SP = 13f;
    // Flat rows separated by a 1 dp hairline every 48 dp touch target at the very least.
    static final int ROW_MIN_DP = 48;
    static final int DIVIDER_DP = 1;

    // v0.4.3 (PadFont v1.3.1 / PadRemote v0.1.21 / PadCTS v1.3.3 cross-patch): a light drag-boundary tick at most
    // every 45 ms; the move that starts a drag never adds a second tick (the grab tick on DOWN already sounded).
    static final long BOUNDARY_HAPTIC_MIN_MS = 45L;

    static final float FLING_SLOTS_PER_SEC = 3f;
    static final float SPRING_K = 280f, SPRING_C = 22f, SPRING_MAX_DT = 0.032f;
    static final float SETTLE_POS = 0.5f, SETTLE_VEL = 5f;

    private Glass() {
    }

    /** v0.3.5: outer capsule translucent alpha (0..255). Light white 0.22..0.35, dark white 0.08..0.14; 0 % = max. */
    static int crystalCapsuleAlpha(boolean dark, int percent) {
        final int p = clampInt(percent, 0, 100);
        final int max = dark ? CAPSULE_DARK_ALPHA_MAX : CAPSULE_LIGHT_ALPHA_MAX;
        final int min = dark ? CAPSULE_DARK_ALPHA_MIN : CAPSULE_LIGHT_ALPHA_MIN;
        return min + (int) Math.round((max - min) * (1.0 - p / 100.0));
    }

    /** v0.3.5: selection pill translucent alpha (0..255). Light black 0.09..0.14, dark white 0.18..0.26. Never opaque. */
    static int crystalPillAlpha(boolean dark, int percent) {
        final int p = clampInt(percent, 0, 100);
        final int max = dark ? PILL_DARK_ALPHA_MAX : PILL_LIGHT_ALPHA_MAX;
        final int min = dark ? PILL_DARK_ALPHA_MIN : PILL_LIGHT_ALPHA_MIN;
        return min + (int) Math.round((max - min) * (1.0 - p / 100.0));
    }

    /** Outer capsule fill: white glass tint in both themes (alpha carries the density). */
    static int crystalCapsuleColor(boolean dark, int percent) {
        return (crystalCapsuleAlpha(dark, percent) << 24) | 0x00FFFFFF;
    }

    /** Selection pill fill: faint ink glass in light, brighter white crystal in dark. */
    static int crystalPillColor(boolean dark, int percent) {
        return (crystalPillAlpha(dark, percent) << 24) | (dark ? 0x00FFFFFF : 0x00000000);
    }

    /** Selected tab icon/label ink: light #111111 / dark #FFFFFF. */
    static int selectedInk(boolean dark) {
        return dark ? SELECTED_INK_DARK : SELECTED_INK_LIGHT;
    }

    /** Unselected tab icon/label: the selected ink at 55 % alpha. */
    static int unselectedInk(boolean dark) {
        return (UNSELECTED_ALPHA << 24) | (selectedInk(dark) & 0x00FFFFFF);
    }

    /** v0.3.5: the bar's alpha is translucent crystal at hardware acceleration; opaque solid only as a fallback. */
    static boolean crystal(boolean hardwareAccelerated) {
        return hardwareAccelerated;
    }

    /** Concentric corner formula: inner radius = outer radius - padding (never below zero). */
    static int innerRadius(int outerDp, int paddingDp) {
        if (outerDp <= 0) return 0;
        final int r = outerDp - Math.max(0, paddingDp);
        return Math.max(0, r);
    }

    /** Snaps a dp gap or padding to the 8 / 16 / 24 dp scale: zero stays zero, any other gap is a multiple of 8 dp, at least 8. */
    static float snap8(float dp) {
        if (Float.isNaN(dp) || Float.isInfinite(dp) || dp == 0f) return 0f;
        final float sign = dp < 0f ? -1f : 1f;
        final long steps = Math.round(Math.abs(dp) / GRID);
        return sign * Math.max(GRID, steps * GRID);
    }

    /** Width of one tab slot inside the bar's padding (px). 0 for a bar too narrow or no tabs. */
    static int tabSlotWidth(int barPx, int count, int padPx) {
        if (count <= 0 || barPx <= 0) return 0;
        final int inner = barPx - 2 * Math.max(0, padPx);
        return inner <= 0 ? 0 : inner / count;
    }

    /** Continuous tab position (0..count-1) under a touch at `xPx` measured from the bar's start. */
    static float tabPositionAt(float xPx, int barPx, int count, int padPx) {
        if (count <= 1) return 0f;
        if (!Float.isFinite(xPx)) return 0f;  // v0.3.9/v0.4.3: a NaN or infinite touch x never moves the pill
        final int slot = tabSlotWidth(barPx, count, padPx);
        if (slot <= 0) return 0f;
        final float p = (xPx - padPx - slot / 2f) / slot;
        if (!Float.isFinite(p)) return 0f;
        return clamp(p, 0f, count - 1);
    }

    /**
     * v0.3.9 (cross-patch with PadCTS v1.2.9 / PayCal v0.4.4): true only for a tap that ends inside the bar and
     * within the touch slop of where it started. A press dragged off the bar and released is not a tap and must
     * not select a tab; NaN coordinates fail closed. `widthPx`/`heightPx` <= 0 (not laid out yet) is never a tap.
     */
    static boolean isTapWithin(float downX, float downY, float upX, float upY, int widthPx, int heightPx, float touchSlopPx) {
        if (widthPx <= 0 || heightPx <= 0) return false;
        if (!Float.isFinite(downX) || !Float.isFinite(downY) || !Float.isFinite(upX) || !Float.isFinite(upY)) return false;
        if (upX < 0f || upX > widthPx || upY < 0f || upY > heightPx) return false;
        final float slop = !Float.isFinite(touchSlopPx) || touchSlopPx < 0f ? 0f : touchSlopPx;
        return Math.abs(upX - downX) <= slop && Math.abs(upY - downY) <= slop;
    }

    /**
     * v0.3.9 (cross-patch with PadCTS v1.2.9 / PayCal v0.4.4): scales the rect [left, top, right, bottom] stored in
     * rect[0..3] around its centre by `scale` and clips it inside [minLeft, minTop, maxRight, maxBottom] in place
     * (no allocation). Keeps the 1.07x magnified selection pill inside the capsule glass at the first/last tab and
     * on a wide bar. A NaN or below-1 scale is treated as 1 (never enlarges), and the inverse case (rect already
     * outside the bounds) still ends inside them.
     */
    static void scaleRectInside(float[] rect, float scale, float minLeft, float minTop, float maxRight, float maxBottom) {
        if (rect == null || rect.length < 4) return;
        final float s = (Float.isNaN(scale) || scale < 1f || Float.isInfinite(scale)) ? 1f : scale;
        final float cx = (rect[0] + rect[2]) / 2f;
        final float cy = (rect[1] + rect[3]) / 2f;
        final float hw = Math.max(0f, rect[2] - rect[0]) * s / 2f;
        final float hh = Math.max(0f, rect[3] - rect[1]) * s / 2f;
        float l = cx - hw, r = cx + hw, t = cy - hh, b = cy + hh;
        if (l < minLeft) l = minLeft;
        if (r > maxRight) r = maxRight;
        if (t < minTop) t = minTop;
        if (b > maxBottom) b = maxBottom;
        rect[0] = l;
        rect[1] = t;
        rect[2] = Math.max(l, r);
        rect[3] = Math.max(t, b);
    }

    /**
     * v0.3.9 (cross-patch with PadCTS v1.2.8 / PadGuard v0.2.5): width (px) of a readable page column — the
     * available width capped at the 960 dp readable width, so a 1280 dp landscape tablet does not stretch rows
     * across the whole screen. A NaN/negative density or available width falls back to the available width.
     */
    static int readableWidthPx(int availablePx, float density) {
        if (availablePx <= 0) return 0;
        if (Float.isNaN(density) || density <= 0f || Float.isInfinite(density)) return availablePx;
        final int cap = Math.round(READABLE_WIDTH_DP * density);
        return Math.min(availablePx, cap);
    }

    /** Left (or top) of the selection pill at a continuous tab position, in px. */
    static float tabPillLeft(int barPx, int count, int padPx, float position) {
        if (count <= 0) return padPx;
        final int slot = tabSlotWidth(barPx, count, padPx);
        if (slot <= 0) return padPx;
        return padPx + clamp(position, 0f, count - 1) * slot;
    }

    /** The tab whose slot centre is nearest to a continuous position. */
    static int tabNearest(float position, int count) {
        if (count <= 1) return 0;
        return (int) clamp(Math.round(clamp(position, 0f, count - 1)), 0, count - 1);
    }

    /**
     * v0.4.3 (PadFont v1.3.1 / PadRemote v0.1.21 / PadCTS v1.3.3 cross-patch): the tab boundary crossed when a
     * dragged pill moves from `prevPos` to `nextPos` (a continuous 0..count-1 slot position). Returns the boundary
     * index k (between slot k-1 and k), or -1 when no slot change happened or the input is not finite. A move
     * inside the same slot (1.1 -> 1.9) crosses no boundary.
     */
    static int crossedBoundary(float prevPos, float nextPos) {
        if (!Float.isFinite(prevPos) || !Float.isFinite(nextPos) || prevPos == nextPos) return -1;
        final int a = (int) Math.floor(prevPos), b = (int) Math.floor(nextPos);
        if (a == b) return -1;
        final int boundary = Math.max(a, b);
        return boundary >= 1 ? boundary : -1;
    }

    /**
     * v0.4.3 (PadGuard v0.2.7 / PadFont v1.3.1 parity): true when a drag boundary tick may fire now — the first
     * tick of a gesture (lastTickMs <= 0), or at least BOUNDARY_HAPTIC_MIN_MS (45 ms) after the previous one. A
     * clock that moved backwards is never due, so a time reset cannot buzz on every move.
     */
    static boolean boundaryHapticDue(long lastTickMs, long nowMs) {
        if (lastTickMs <= 0L) return true;
        if (nowMs < lastTickMs) return false;  // v0.4.3 audit: compare before subtracting so an extreme backwards clock cannot overflow into "due"
        return nowMs - lastTickMs >= BOUNDARY_HAPTIC_MIN_MS;
    }

    /**
     * Where the pill settles after a drag or a tap: the nearest slot, or one slot in the fling direction when the
     * release velocity is faster than {@link #FLING_SLOTS_PER_SEC} slots per second (deceleration snap).
     */
    static int tabSnap(float position, float velocityPxPerSec, float slotPx, int count) {
        if (count <= 1) return 0;
        final int nearest = tabNearest(position, count);
        if (slotPx <= 0f || !Float.isFinite(velocityPxPerSec)) return nearest;
        final float slotsPerSec = velocityPxPerSec / slotPx;
        final int step = slotsPerSec > FLING_SLOTS_PER_SEC ? 1 : slotsPerSec < -FLING_SLOTS_PER_SEC ? -1 : 0;
        if (step == 0) return nearest;
        final int next = nearest + step;
        return next < 0 ? 0 : Math.min(count - 1, next);
    }

    /**
     * One step of the damped spring that settles the pill (under-damped: a small elastic overshoot, then rest).
     * Returns {new position, new velocity}. A hostile or zero dt changes nothing; positions stay finite.
     */
    static float[] springStep(float pos, float vel, float target, float dt) {
        final float want = Float.isFinite(target) ? target : 0f;
        if (!Float.isFinite(pos) || !Float.isFinite(vel) || !Float.isFinite(target)) return new float[]{want, 0f};
        final float d = (dt > 0f && Float.isFinite(dt)) ? Math.min(dt, SPRING_MAX_DT) : 0f;
        if (d == 0f) return new float[]{pos, vel};
        final float a = -SPRING_K * (pos - want) - SPRING_C * vel;
        final float v = vel + a * d;
        final float p = pos + v * d;
        if (!Float.isFinite(p) || !Float.isFinite(v)) return new float[]{want, 0f};
        return new float[]{p, v};
    }

    /** True once the spring is close enough to its target to stop animating. */
    static boolean springSettled(float pos, float vel, float target) {
        if (!Float.isFinite(pos) || !Float.isFinite(vel) || !Float.isFinite(target)) return false;
        return Math.abs(pos - target) < SETTLE_POS && Math.abs(vel) < SETTLE_VEL;
    }

    /**
     * Extra bottom padding a scrolling page keeps under its content so the last item can scroll clear of the
     * floating bar (bar height + its margin above the navigation bar + the navigation bar inset + a 4 dp grid gap).
     */
    static int scrollBottomSpace(int barHeightPx, int marginPx, int insetPx) {
        return Math.max(0, barHeightPx) + Math.max(0, marginPx) + Math.max(0, insetPx) + GAP_IN;
    }

    private static float clamp(float v, float lo, float hi) {
        if (!Float.isFinite(v)) return lo;  // v0.4.3: NaN / ±Infinity fail closed to the low end
        return v < lo ? lo : Math.min(v, hi);
    }

    private static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
