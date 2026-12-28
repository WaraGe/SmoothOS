package dev.warage.smoothos;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

/**
 * v0.3.5: the floating <b>clear crystal glass</b> capsule menu (bottom bar on a phone, vertical menu bar in the
 * tablet rail), same formula as PayCal v0.4.2 and PadGuard v0.2.3.
 *
 * Pure Android: no third-party library, no new permission, no frosted blur (RenderEffect is never used), and no
 * opaque white/black inverted pill. On the app's pure #FFFFFF / #000000 background the outer capsule is white glass
 * (light alpha 0.22..0.35, dark 0.08..0.14) with a 1 dp hairline, a 1.5 dp specular rim and a top lens highlight;
 * the selection pill is translucent glass too (light ink 0.09..0.14, dark white 0.18..0.26) with a 1.25 dp rim and
 * its own lens highlight, radius following the concentric corner formula (outer 28 dp - padding 4 dp = inner 24 dp).
 * The alpha LinearGradients are confined to the rim/lens paints of this bar. The pill follows a drag across the
 * tabs, grows to 1.07x the moment it is grabbed with a haptic tick, and settles on a tab with a velocity-aware
 * damped spring snap. Selected ink is light #111111 / dark #FFFFFF, unselected 55 % alpha.
 * Each tab is still a real focusable, clickable child with a content description for TalkBack and a gamepad.
 * The idea of the draggable droplet pill comes from Kashifstar151/rn-liquid-glass-bottom-tabs (MIT); this is an
 * independent Java implementation, no code copied.
 */
final class LiquidGlassTabBar extends FrameLayout {
    interface OnTab {
        void onTabSelected(int index);
    }

    private static final int ICON_COUNT = 6;

    private final boolean vertical;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillLensPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path glassPath = new Path();
    private final Path pillPath = new Path();
    private final int pad, radius, pillRadius, hairline, focusStroke;
    private final float rimWidth, pillRimWidth;
    private int lastW, lastH;
    private final String[] labels = new String[ICON_COUNT];
    private final Tab[] tabs = new Tab[ICON_COUNT];

    private OnTab listener;
    private int count, selected, preview = -1;
    private float position, slotVel, grabScale = 1f;
    private boolean dragging, grabbed, springing, scaleAnimating;
    private float downX, downY;
    private int slop;
    private VelocityTracker velocity;
    private long lastFrame;
    private boolean framePosted;

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long time) {
            framePosted = false;
            final float dt = lastFrame == 0L ? 0f : Math.max(0f, Math.min(0.05f, (time - lastFrame) / 1_000_000_000f));
            lastFrame = time;
            boolean more = false;
            if (springing && !dragging) {
                final float[] st = Glass.springStep(position, slotVel, selected, dt);
                position = st[0];
                slotVel = st[1];
                if (Glass.springSettled(position, slotVel, selected)) {
                    position = selected;
                    slotVel = 0f;
                    springing = false;
                } else {
                    position = clamp(position, 0f, count - 1);
                    more = true;
                }
            }
            if (scaleAnimating) {
                final float want = grabbed ? Glass.GRAB_SCALE : 1f;
                grabScale += (want - grabScale) * Math.min(1f, dt * 18f);
                if (Math.abs(want - grabScale) < 0.002f) {
                    grabScale = want;
                    scaleAnimating = false;
                } else {
                    more = true;
                }
            }
            invalidate();
            if (more) postFrame();
        }
    };

    LiquidGlassTabBar(Context c, boolean vertical) {
        super(c);
        this.vertical = vertical;
        final Context ctx = c;
        pad = Ui.dp(ctx, Glass.BAR_PAD);
        radius = Ui.dp(ctx, Glass.BAR_RADIUS);
        pillRadius = Ui.dp(ctx, Glass.innerRadius(Glass.BAR_RADIUS, Glass.BAR_PAD));
        hairline = Math.max(1, Ui.dp(ctx, 1));
        focusStroke = Math.max(1, Ui.dp(ctx, Glass.ICON_STROKE_DP));
        rimWidth = Math.max(1f, Ui.dp(ctx, Glass.SPECULAR_RIM_DP));
        pillRimWidth = Math.max(1f, Ui.dp(ctx, Glass.PILL_RIM_DP));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(rimWidth);
        lensPaint.setStyle(Paint.Style.FILL);
        pillRimPaint.setStyle(Paint.Style.STROKE);
        pillRimPaint.setStrokeWidth(pillRimWidth);
        pillLensPaint.setStyle(Paint.Style.FILL);
        slop = android.view.ViewConfiguration.get(ctx).getScaledTouchSlop();
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        // Elevation level 2 (the floating bar); the capsule outline gives the platform shadow.
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        setHapticFeedbackEnabled(true);
        setElevation(Ui.dp(ctx, Glass.ELEVATION_2_DP));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);  // each tab child is its own TalkBack node
        for (int i = 0; i < ICON_COUNT; ++i) {
            final int k = i;
            final Tab t = tabs[i] = new Tab(ctx, i);
            t.setClickable(true);
            t.setFocusable(true);
            t.setMinimumHeight(Ui.dp(ctx, Glass.BAR_SLOT));
            t.setOnClickListener(v -> select(k, true));
            t.setOnFocusChangeListener((v, has) -> invalidate());
            t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            addView(t);
        }
    }

    /** Sets the six tab labels and marks the first tab selected. */
    void setLabels(String[] names) {
        count = Math.min(ICON_COUNT, names == null ? 0 : names.length);
        for (int i = 0; i < ICON_COUNT; ++i) {
            labels[i] = names != null && i < names.length ? names[i] : "";
            tabs[i].setVisibility(i < count ? VISIBLE : GONE);
        }
        selected = 0;
        position = 0f;
        updateStates();
        requestLayout();
        invalidate();
    }

    void setOnTabSelected(OnTab l) {
        listener = l;
    }

    /** Keeps the bar in step with the page (on start, back press or a shortcut); animates unless told not to. */
    void setSelected(int index, boolean animate) {
        if (count <= 0) return;
        final int to = clampInt(index, 0, count - 1);
        if (to == selected && !animate) {
            position = to;
            springing = false;
            updateStates();
            invalidate();
            return;
        }
        if (to == selected && Math.abs(position - selected) < 0.01f) return;
        selected = to;
        updateStates();
        if (animate && !dragging) {
            springing = true;
            postFrame();
        } else if (!dragging) {
            position = to;
            slotVel = 0f;
            springing = false;
        }
        invalidate();
    }

    private void select(int index, boolean tell) {
        if (index < 0 || index >= count) return;
        final boolean changed = index != selected;
        selected = index;
        updateStates();
        if (!dragging) {
            springing = true;
            postFrame();
        }
        invalidate();
        if (changed) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (changed && tell && listener != null) listener.onTabSelected(index);
    }

    private void updateStates() {
        for (int i = 0; i < ICON_COUNT; ++i) {
            final boolean on = i == selected;
            final boolean was = tabs[i].isSelected();
            tabs[i].setSelected(on);
            tabs[i].setContentDescription(labels[i]);
            tabs[i].setBold(on);
            // v0.3.6: TalkBack hears that the newly chosen tab is selected (no announcement for the first layout).
            if (on && !was && i < count && isAttachedToWindow()) tabs[i].sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
        }
    }

    private void updatePreview() {
        for (int i = 0; i < ICON_COUNT; ++i) tabs[i].setBold(i == selected || i == preview);
    }

    private void grab(boolean on) {
        if (grabbed == on && !scaleAnimating) return;
        if (on) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        grabbed = on;
        scaleAnimating = true;
        postFrame();
    }

    private void postFrame() {
        if (framePosted) return;
        framePosted = true;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (framePosted) {
            Choreographer.getInstance().removeFrameCallback(frame);
            framePosted = false;
        }
        recycleVelocity();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final int wantW = vertical ? getSuggestedMinimumWidth() : Ui.dp(getContext(), 280);
        final int wantH = vertical ? Ui.dp(getContext(), Glass.BAR_PAD * 2 + Glass.BAR_SLOT * Math.max(1, count)) : Ui.dp(getContext(), Glass.BAR_HEIGHT);
        final int w = resolveSize(wantW, widthSpec), h = resolveSize(wantH, heightSpec);
        setMeasuredDimension(w, h);
        final int slotH = Ui.dp(getContext(), Glass.BAR_SLOT);
        if (vertical) {
            final int slotW = Math.max(0, w - 2 * pad);
            for (int i = 0; i < ICON_COUNT; ++i)
                tabs[i].measure(MeasureSpec.makeMeasureSpec(slotW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(slotH, MeasureSpec.EXACTLY));
        } else {
            final int slotW = Glass.tabSlotWidth(w, Math.max(1, count), pad);
            for (int i = 0; i < ICON_COUNT; ++i)
                tabs[i].measure(MeasureSpec.makeMeasureSpec(slotW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(slotH, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final int w = r - l, h = b - t;
        if (vertical) {
            final int slotH = (h - 2 * pad) / Math.max(1, count);
            for (int i = 0; i < count; ++i) tabs[i].layout(pad, pad + i * slotH, w - pad, pad + (i + 1) * slotH);
        } else {
            final int slotW = Glass.tabSlotWidth(w, Math.max(1, count), pad);
            final int slotH = h - 2 * pad;
            for (int i = 0; i < count; ++i) tabs[i].layout(pad + i * slotW, pad, pad + (i + 1) * slotW, pad + slotH);
        }
    }

    /** Rebuilds the rim/lens alpha gradients for the current size (only this bar uses shaders). */
    private void buildHighlights(int w, int h) {
        if (w == lastW && h == lastH) return;
        lastW = w;
        lastH = h;
        final boolean dark = !Ui.light;
        final boolean crystal = Glass.crystal(isHardwareAccelerated());
        if (!crystal) {
            rimPaint.setShader(null);
            lensPaint.setShader(null);
            pillRimPaint.setShader(null);
            pillLensPaint.setShader(null);
            return;
        }
        rimPaint.setShader(new LinearGradient(0f, 0f, w, h,
                new int[]{dark ? Glass.RIM_DARK_TOP : Glass.RIM_LIGHT_TOP, dark ? Glass.RIM_DARK_MID : Glass.RIM_LIGHT_MID,
                        dark ? Glass.RIM_DARK_BOTTOM : Glass.RIM_LIGHT_BOTTOM},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        lensPaint.setShader(new LinearGradient(0f, 0f, 0f, h * 0.45f,
                new int[]{dark ? Glass.LENS_DARK_TOP : Glass.LENS_LIGHT_TOP, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        pillRimPaint.setShader(new LinearGradient(0f, pad, w, h - pad,
                new int[]{dark ? Glass.PILL_RIM_DARK_TOP : Glass.PILL_RIM_LIGHT_TOP, dark ? Glass.PILL_RIM_DARK_MID : Glass.PILL_RIM_LIGHT_MID,
                        dark ? Glass.PILL_RIM_DARK_BOTTOM : Glass.PILL_RIM_LIGHT_BOTTOM},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        pillLensPaint.setShader(new LinearGradient(0f, pad, 0f, pad + (h - 2f * pad) * 0.48f,
                new int[]{dark ? Glass.PILL_LENS_DARK_TOP : Glass.PILL_LENS_LIGHT_TOP, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        final int w = getWidth(), h = getHeight();
        if (w > 0 && h > 0) {
            buildHighlights(w, h);
            final boolean dark = !Ui.light;
            final boolean crystal = Glass.crystal(c.isHardwareAccelerated());

            // 1) outer capsule: clear translucent crystal glass (never opaque, no blur), 1 dp hairline, 1.5 dp rim + top lens
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Glass.crystalCapsuleColor(dark, Glass.CRYSTAL_PERCENT));
            c.drawRoundRect(0f, 0f, w, h, radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(hairline);
            paint.setColor(dark ? Glass.CAPSULE_BORDER_DARK : Glass.CAPSULE_BORDER_LIGHT);
            final float half = hairline / 2f;
            c.drawRoundRect(half, half, w - half, h - half, radius - half, radius - half, paint);
            if (crystal) {
                final float rh = rimWidth / 2f;
                c.drawRoundRect(rh, rh, w - rh, h - rh, Math.max(0f, radius - rh), Math.max(0f, radius - rh), rimPaint);
                glassPath.reset();
                glassPath.addRoundRect(0f, 0f, w, h, radius, radius, Path.Direction.CW);
                c.save();
                c.clipPath(glassPath);
                c.drawRoundRect(0f, 0f, w, h, radius, radius, lensPaint);
                c.restore();
            }

            // 2) the selection pill: translucent glass (never the opaque inverted pill), 1.25 dp rim + its own lens,
            //    growing on grab and sliding with the drag
            final int slotPx = vertical ? Glass.tabSlotWidth(h, Math.max(1, count), pad) : Glass.tabSlotWidth(w, Math.max(1, count), pad);
            final float left = vertical ? pad : Glass.tabPillLeft(w, Math.max(1, count), pad, position);
            final float top = vertical ? Glass.tabPillLeft(h, Math.max(1, count), pad, position) : pad;
            final float pw = vertical ? w - 2f * pad : slotPx;
            final float ph = vertical ? slotPx : h - 2f * pad;
            final float cx = left + pw / 2f, cy = top + ph / 2f;
            c.save();
            c.scale(grabScale, grabScale, cx, cy);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Glass.crystalPillColor(dark, Glass.CRYSTAL_PERCENT));
            c.drawRoundRect(left, top, left + pw, top + ph, pillRadius, pillRadius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(hairline);
            paint.setColor(dark ? Glass.PILL_BORDER_DARK : Glass.PILL_BORDER_LIGHT);
            c.drawRoundRect(left + half, top + half, left + pw - half, top + ph - half, pillRadius - half, pillRadius - half, paint);
            if (crystal) {
                final float prh = pillRimWidth / 2f;
                c.drawRoundRect(left + prh, top + prh, left + pw - prh, top + ph - prh,
                        Math.max(0f, pillRadius - prh), Math.max(0f, pillRadius - prh), pillRimPaint);
                pillPath.reset();
                pillPath.addRoundRect(left, top, left + pw, top + ph, pillRadius, pillRadius, Path.Direction.CW);
                c.save();
                c.clipPath(pillPath);
                c.drawRoundRect(left, top, left + pw, top + ph, pillRadius, pillRadius, pillLensPaint);
                c.restore();
            }
            c.restore();

            // 3) a focus ring for a gamepad or keyboard on any tab
            for (int i = 0; i < count; ++i) {
                if (!tabs[i].isFocused()) continue;
                final float fw = vertical ? w - 2f * pad : slotPx, fh = vertical ? slotPx : h - 2f * pad;
                final float fl = vertical ? pad : pad + i * slotPx;
                final float ft = vertical ? pad + i * slotPx : pad;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(focusStroke);
                paint.setColor(Ui.TEXT);
                c.drawRoundRect(fl + focusStroke / 2f, ft + focusStroke / 2f, fl + fw - focusStroke / 2f, ft + fh - focusStroke / 2f,
                        pillRadius - focusStroke / 2f, pillRadius - focusStroke / 2f, paint);
            }
        }
        super.dispatchDraw(c);
    }

    // ---- touch: a tap goes to the child (click), a drag is taken over by the bar ----

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                preview = -1;
                if (velocity == null) velocity = VelocityTracker.obtain(); else velocity.clear();
                velocity.addMovement(ev);
                grab(true);
                return false;
            case MotionEvent.ACTION_MOVE:
                final float dx = ev.getX() - downX, dy = ev.getY() - downY;
                if (!dragging && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                    dragging = true;
                    preview = selected;
                    for (int i = 0; i < count; ++i) tabs[i].setPressed(false);
                    final ViewGroup p = (ViewGroup) getParent();
                    if (p != null) p.requestDisallowInterceptTouchEvent(true);
                    updatePreview();
                    dragTo(ev);
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) {
                    grab(false);
                    preview = -1;
                    recycleVelocity();
                }
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                if (velocity == null) velocity = VelocityTracker.obtain(); else velocity.clear();
                velocity.addMovement(ev);
                grab(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                dragging = true;
                if (velocity != null) velocity.addMovement(ev);
                dragTo(ev);
                return true;
            case MotionEvent.ACTION_UP:
                if (velocity != null) {
                    velocity.addMovement(ev);
                    velocity.computeCurrentVelocity(1000);
                }
                final float v = velocity == null ? 0f : (vertical ? velocity.getYVelocity() : velocity.getXVelocity());
                final float slotPx = vertical ? Glass.tabSlotWidth(getHeight(), Math.max(1, count), pad) : Glass.tabSlotWidth(getWidth(), Math.max(1, count), pad);
                final int target = Glass.tabSnap(position, v, slotPx, count);
                slotVel = slotPx > 0 ? clamp(v / slotPx, -12f, 12f) : 0f;
                dragging = false;
                preview = -1;
                grab(false);
                recycleVelocity();
                updatePreview();
                select(target, true);
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                preview = -1;
                grab(false);
                recycleVelocity();
                updatePreview();
                select(selected, false);
                return true;
            default:
                return super.onTouchEvent(ev);
        }
    }

    private void dragTo(MotionEvent ev) {
        if (count <= 0) return;
        final float raw = vertical
                ? Glass.tabPositionAt(ev.getY(), getHeight(), count, pad)
                : Glass.tabPositionAt(ev.getX(), getWidth(), count, pad);
        // a little give at the ends while the finger is held beyond the first or last tab
        position = clamp(raw, 0f, count - 1);
        final int near = Glass.tabNearest(position, count);
        if (near != preview) {
            preview = near;
            updatePreview();
        }
        invalidate();
    }

    private void recycleVelocity() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    /** One tab: the icon and label are drawn here (a real view, so TalkBack and a gamepad reach it). */
    private final class Tab extends View {
        private final int index;
        private boolean bold;

        Tab(Context c, int index) {
            super(c);
            this.index = index;
            setBackground(null);
        }

        void setBold(boolean b) {
            if (bold == b) return;
            bold = b;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            final Context ctx = getContext();
            final boolean on = index == selected || index == preview;
            final boolean dark = !Ui.light;
            final int color = on ? Glass.selectedInk(dark) : Glass.unselectedInk(dark);
            if (vertical) {
                final float icon = Ui.dp(ctx, 20);
                final float left = Ui.dp(ctx, 16);
                final float top = (getHeight() - icon) / 2f;
                icon(c, index, left, top, icon, color);
                final float tx = left + icon + Ui.dp(ctx, 12);
                final float ty = getHeight() / 2f - (paint.ascent() + paint.descent()) / 2f;
                paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                paint.setTextSize(Ui.pxForSp(ctx, 14, 1.2f));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color);
                paint.setTextAlign(Paint.Align.LEFT);
                c.drawText(labels[index], tx, ty, paint);
            } else {
                final float icon = Ui.dp(ctx, 18);
                final float cx = getWidth() / 2f;
                final float iconTop = Ui.dp(ctx, 6);
                icon(c, index, cx - icon / 2f, iconTop, icon, color);
                final float ty = getHeight() - Ui.dp(ctx, 8);
                paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                paint.setTextSize(Ui.pxForSp(ctx, 10.5f, 1.2f));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color);
                paint.setTextAlign(Paint.Align.CENTER);
                c.drawText(labels[index], cx, ty, paint);
            }
        }

        /** One 24 dp grid line icon, 4 dp keyline padding, a single 1.5 dp stroke and round caps; no other style. */
        private void icon(Canvas c, int which, float x, float y, float size, int color) {
            final float s = size / Glass.ICON_GRID_DP;
            c.save();
            c.translate(x, y);
            c.scale(s, s);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(Ui.dp(getContext(), Glass.ICON_STROKE_DP) / s);
            paint.setColor(color);
            paint.setTextAlign(Paint.Align.LEFT);
            path.reset();
            switch (which % 6) {
                case 0:  // home
                    path.moveTo(4, 11); path.lineTo(12, 4); path.lineTo(20, 11);
                    path.moveTo(6, 10); path.lineTo(6, 20); path.lineTo(18, 20); path.lineTo(18, 10);
                    path.moveTo(10, 20); path.lineTo(10, 14); path.lineTo(14, 14); path.lineTo(14, 20);
                    break;
                case 1:  // 120Hz: a bolt
                    path.moveTo(13, 3); path.lineTo(6, 13); path.lineTo(11, 13); path.lineTo(10, 21);
                    path.lineTo(18, 10); path.lineTo(13, 10); path.close();
                    break;
                case 2:  // picture: a frame with hills and a sun
                    path.moveTo(4, 5); path.lineTo(20, 5); path.lineTo(20, 19); path.lineTo(4, 19); path.close();
                    path.moveTo(5, 17); path.lineTo(10, 12); path.lineTo(13, 15); path.lineTo(16, 11); path.lineTo(19, 16);
                    path.addCircle(8.5f, 8.5f, 1.4f, Path.Direction.CW);
                    break;
                case 3:  // lab: a flask
                    path.moveTo(9, 4); path.lineTo(15, 4);
                    path.moveTo(10, 4); path.lineTo(10, 10); path.lineTo(5, 19); path.lineTo(19, 19);
                    path.lineTo(14, 10); path.lineTo(14, 4);
                    path.moveTo(8, 15); path.lineTo(16, 15);
                    break;
                case 4:  // connection: two nodes joined
                    path.moveTo(5, 12); path.lineTo(19, 12);
                    path.addCircle(6, 12, 2.3f, Path.Direction.CW);
                    path.addCircle(18, 12, 2.3f, Path.Direction.CW);
                    break;
                default:  // about: an information circle
                    path.addCircle(12, 12, 8, Path.Direction.CW);
                    path.moveTo(12, 11); path.lineTo(12, 17);
                    break;
            }
            c.drawPath(path, paint);
            if (which % 6 == 5) {  // the dot of the information icon
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 8, 1.1f, paint);
            }
            c.restore();
        }
    }
}
