package dev.warage.smoothos;

import static dev.warage.smoothos.Lang.t;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Shared looks. Dark, because it is opened between games. White stands for the game's own frames and teal for the ones
 * the app adds, as in the icon, so teal is kept for "interpolating" and for the one thing to press next.
 * Everything that can be pressed is 48 dp high at least and shows a ring when a gamepad's buttons move onto it.
 */
final class Ui {
    // SmoothOS: pure #FFFFFF (light) or pure #000000 (dark) backgrounds only; no gradients, no coloured orbs.
    // v0.3.5: flat Nothing OS / iOS Settings surfaces — 1 dp hairlines instead of boxes, and the clear crystal glass
    // tone of the floating tab bar (same formula as PayCal v0.4.2 / PadGuard v0.2.3).
    static int BG = 0xFF000000, RAIL = 0xFF000000, CARD = 0xFF000000, FIELD = 0xFF000000, LINE = 0xFF262626,
            TEXT = 0xFFFFFFFF, DIM = 0xFFA0A0A0, ACCENT = 0xFFFFFFFF, ON_ACCENT = 0xFF000000, WARN = 0xFFFFFFFF,
            GLASS = 0x14FFFFFF, GLASS_SURFACE = 0x1CFFFFFF, GLASS_PILL = 0x38FFFFFF, GLASS_LINE = 0x33FFFFFF;
    static boolean light;

    /** Reads the theme setting: system (follows the system's light/dark), light (#FFFFFF), dark (#000000). */
    static void applyTheme(android.content.Context c) {
        final String theme = SafePrefs.of(c.getApplicationContext().getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)).getString("theme", "system");
        final boolean dark = theme.equals("dark") || theme.equals("system")
                && (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        light = !dark;
        if (light) {
            BG = RAIL = CARD = FIELD = 0xFFFFFFFF;
            LINE = 0xFFE8EAED;
            TEXT = 0xFF000000;
            DIM = 0xFF555555;
            ACCENT = 0xFF000000;
            ON_ACCENT = 0xFFFFFFFF;
            WARN = 0xFF000000;
            GLASS = 0x0A000000;
            GLASS_SURFACE = Glass.crystalCapsuleColor(false, Glass.CRYSTAL_PERCENT);
            GLASS_PILL = Glass.crystalPillColor(false, Glass.CRYSTAL_PERCENT);
            GLASS_LINE = 0x1F000000;
        } else {
            BG = RAIL = CARD = FIELD = 0xFF000000;
            LINE = 0xFF262626;
            TEXT = 0xFFFFFFFF;
            DIM = 0xFFA0A0A0;
            ACCENT = 0xFFFFFFFF;
            ON_ACCENT = 0xFF000000;
            WARN = 0xFFFFFFFF;
            GLASS = 0x14FFFFFF;
            GLASS_SURFACE = Glass.crystalCapsuleColor(true, Glass.CRYSTAL_PERCENT);
            GLASS_PILL = Glass.crystalPillColor(true, Glass.CRYSTAL_PERCENT);
            GLASS_LINE = 0x33FFFFFF;
        }
    }

    static int dp(View v, float d) {
        return dp(v.getContext(), d);
    }

    static int dp(Context c, float d) {
        return Math.round(d * c.getResources().getDisplayMetrics().density);
    }

    /** A context whose system font scale is capped (1.25x for popups and lists, so huge accessibility fonts still fit). */
    static Context capped(Context base, float cap) {
        final Configuration c = new Configuration(base.getResources().getConfiguration());
        final float fs = c.fontScale > 0f ? c.fontScale : 1f;
        if (fs <= cap) return base;
        c.fontScale = cap;
        try {
            return base.createConfigurationContext(c);
        } catch (RuntimeException e) {
            return base;
        }
    }

    static float fontScale(Context c) {
        final float f = c.getResources().getConfiguration().fontScale;
        return f > 0f ? f : 1f;
    }

    /** Text size in pixels with the system font scale capped: buttons/chips 1.2x, body/popups 1.25x. */
    static float pxForSp(Context c, float sp, float cap) {
        return sp * c.getResources().getDisplayMetrics().density * Math.min(fontScale(c), cap);
    }

    static void size(TextView t, float sp, float cap) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, pxForSp(t.getContext(), sp, cap));
    }

    static TextView text(Context a, String s, float sp, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        size(t, sp, 1.25f);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    static TextView bold(Context a, String s, float sp, int color) {
        final TextView t = text(a, s, sp, color);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** The name of a page. */
    static TextView heading(Context a, LinearLayout into, String s) {
        final TextView t = bold(a, s, 20, TEXT);
        t.setAccessibilityHeading(true);
        into.addView(t);
        gap(t, Glass.snap8(Glass.GAP_IN));
        return t;
    }

    /**
     * v0.3.5: the hero status — the one big thing at the top of the screen (e.g. "120 Hz", "60 Hz", "연결 대기"),
     * 42 sp bold tabular-nums with the tight -0.02em tracking of Nothing OS / iOS Settings.
     */
    static TextView hero(Context a, String s, int color) {
        final TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, pxForSp(a, Glass.HERO_SP, 1.2f));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setFontFeatureSettings(Glass.TABULAR_FEATURES);
        t.setLetterSpacing(Glass.HERO_LETTER_SPACING);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setAccessibilityHeading(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** The one-line summary under the hero (battery temperature · active mode · boot mode), 13 sp dim. */
    static TextView summary(Context a, String s, int color) {
        final TextView t = text(a, s, Glass.SUMMARY_SP, color);
        t.setSingleLine(false);
        return t;
    }

    /**
     * v0.3.6: a compact non-interactive status pill under the hero (reboot re-apply · thermal pause · power saving).
     * Filled with the theme's text colour and inverse ink like a strong badge, bold 13 sp, wrapping on a 360 dp phone.
     */
    static TextView statusBadge(Context a, String s) {
        final TextView t = new TextView(a);
        t.setText(s);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        size(t, 13, 1.2f);
        t.setTextColor(ON_ACCENT);
        t.setBackground(shape(a, TEXT, Glass.PILL_RADIUS, 0));
        final int px = dp(a, 12), py = dp(a, 6);
        t.setPadding(px, py, px, py);
        t.setSingleLine(false);
        t.setFocusable(false);
        t.setClickable(false);
        return t;
    }

    /**
     * v0.3.7: turns the hero status pill into a one-tap action while something can be done (the re-apply badge), with
     * a 48 dp touch height, ripple and focus ring; back to a plain non-clickable pill when nothing is to be done. The
     * tag remembers the last state so the one-second refresh does not rebuild the ripple every time.
     */
    static void statusBadgeAction(TextView t, boolean on) {
        final Boolean was = (Boolean) t.getTag();
        if (was != null && was == on) return;
        t.setTag(on);
        t.setClickable(on);
        t.setFocusable(on);
        final Context a = t.getContext();
        if (on) {
            t.setMinHeight(dp(a, 48));
            t.setMinimumHeight(dp(a, 48));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setBackground(press(a, TEXT, TEXT, Glass.PILL_RADIUS));
        } else {
            t.setMinHeight(0);
            t.setMinimumHeight(0);
            t.setGravity(Gravity.TOP | Gravity.START);
            t.setBackground(shape(a, TEXT, Glass.PILL_RADIUS, 0));
        }
    }

    /** A 1 dp hairline that sets a flat section or row off from the one before it. */
    static View divider(Context a, LinearLayout into, float aboveDp) {
        final View line = new View(a);
        line.setBackgroundColor(LINE);
        final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, Glass.DIVIDER_DP)));
        l.topMargin = dp(a, Glass.snap8(aboveDp));
        into.addView(line, l);
        return line;
    }

    /** A flat 48 dp row under a 1 dp divider (Nothing OS / iOS Settings list row). Add the row's content to it. */
    static LinearLayout dividerRow(Context a, LinearLayout into, float aboveDp) {
        divider(a, into, aboveDp);
        final LinearLayout row = line(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setMinimumHeight(dp(a, Glass.ROW_MIN_DP));
        row.setPadding(0, dp(a, 8), 0, dp(a, 8));
        into.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** The name of a group on a page, with a line above it that sets it off from the one before. */
    static TextView section(Context a, LinearLayout into, String s) {
        final View line = new View(a);
        line.setBackgroundColor(LINE);
        final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 1)));
        l.topMargin = dp(a, Glass.GAP_OUT);
        into.addView(line, l);
        final TextView t = bold(a, s, 16, TEXT);
        t.setAccessibilityHeading(true);
        into.addView(t);
        gap(t, Glass.snap8(Glass.GAP_IN));
        return t;
    }

    static TextView note(Context a, LinearLayout into, String s, float above) {
        final TextView t = text(a, s, 14, DIM);
        into.addView(t);
        gap(t, Glass.snap8(above));
        return t;
    }

    /**
     * v0.5.3 (PadGuard v0.3.5 · PadCTS v1.3.11 parity): one full-width tappable detail row — at least 48 dp high,
     * clickable and focusable with the monochrome press ripple, no decorative icon, up to 4 lines ending in an ellipsis.
     * The whole row carries the TalkBack description; the inner label is skipped so it is read once.
     */
    static LinearLayout detailRow(Context a, LinearLayout into, String value, String contentDesc, Runnable action) {
        return detailRow(a, into, value, contentDesc, action, null);
    }

    /**
     * v0.5.4: the same row plus an optional long-press action (the failed download row long-pressed copies its masked
     * detail). TalkBack exposes it as the standard long-click action of the row; the spoken text is unchanged.
     */
    static LinearLayout detailRow(Context a, LinearLayout into, String value, String contentDesc, Runnable action, Runnable longPress) {
        final LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(a, 48));
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(press(a, 0, 0, Glass.PILL_RADIUS));
        row.setContentDescription(contentDesc);
        final TextView label = text(a, value, 14, DIM);
        label.setSingleLine(false);
        label.setMaxLines(4);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setOnClickListener(v -> action.run());
        if (longPress != null) row.setOnLongClickListener(v -> {
            longPress.run();
            return true;
        });
        into.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        gap(row, 4);
        return row;
    }

    /**
     * v0.4.1: the one inline message line for text fields — the same look, placement and polite live region as the
     * numeric fields' error line (13 sp bold WARN, hidden until there is a message). Added at the end of `into`;
     * call {@link #inlineError(TextView, String)} with the message to show or "" to hide it.
     */
    static TextView inlineError(Activity a, LinearLayout into) {
        final TextView t = text(a, "", 13, WARN);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.15f);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        t.setVisibility(View.GONE);
        into.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    /** v0.4.1: shows `message` in an inline message line, or hides it when empty (the same text is not set again). */
    static void inlineError(TextView error, String message) {
        if (error == null) return;
        final String m = message == null ? "" : message;
        if (m.isEmpty()) {
            error.setVisibility(View.GONE);
            return;
        }
        if (!m.contentEquals(error.getText())) error.setText(m);
        error.setVisibility(View.VISIBLE);
    }

    /** Things side by side, each as high as it is: with the texts on one line, as is the default, the lower ones are cut off. */
    static LinearLayout line(Context a) {
        final LinearLayout c = new LinearLayout(a);
        c.setBaselineAligned(false);
        c.setGravity(Gravity.CENTER_VERTICAL);
        return c;
    }

    /**
     * Buttons side by side when the screen is at least 480 dp wide, and one under another on a 360 dp phone so that
     * long labels wrap instead of being cut off at the edge. Buttons put into a stacked row fill its width.
     */
    static LinearLayout actions(Context a, LinearLayout into) {
        final LinearLayout c = new LinearLayout(a);
        final boolean beside = a.getResources().getConfiguration().screenWidthDp >= 480;
        c.setOrientation(beside ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        c.setBaselineAligned(false);
        if (beside) {
            c.setGravity(Gravity.CENTER_VERTICAL);
            c.setTag("row");
        } else {
            c.setTag("stack");
        }
        into.addView(c, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return c;
    }

    /** Space to the left of a button in a row; nothing when the buttons are stacked one under another. */
    static void sep(View v, float d) {
        final android.view.ViewParent p = v.getParent();
        if (p instanceof LinearLayout && ((LinearLayout) p).getOrientation() == LinearLayout.HORIZONTAL)
            ((LinearLayout.LayoutParams) v.getLayoutParams()).leftMargin = dp(v, Glass.snap8(d));
    }

    static LinearLayout column(Context a) {
        final LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    /**
     * v0.3.5: a flat section separated by a 1 dp hairline — no rounded box, no elevation, no nested card. The divider
     * is the section's own first child, so hiding the section (Ui.show) hides its hairline too. The content sits on
     * the page's single left alignment axis (page side padding), directly on pure #FFFFFF / #000000.
     */
    static LinearLayout panel(Context a, LinearLayout into) {
        final LinearLayout c = column(a);
        final int top = dp(a, Glass.GAP_IN);
        c.setPadding(0, top, 0, 0);
        final View line = new View(a);
        line.setBackgroundColor(LINE);
        final LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, Glass.DIVIDER_DP)));
        ll.topMargin = dp(a, Glass.GAP_OUT) - top;  // 24 dp above the hairline in total
        c.addView(line, ll);
        into.addView(c, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return c;
    }

    private static GradientDrawable shape(Context a, int color, float radius, int ring) {
        final GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(a, radius));
        if (ring != 0) g.setStroke(dp(a, ring == LINE || ring == GLASS_LINE ? 1 : 2), ring);
        return g;
    }

    /** A background that shows presses, and a ring while a gamepad or keyboard is on it. `on`: the colour while selected or checked. */
    static Drawable press(Context a, int color, int on, float radius) {
        final StateListDrawable s = new StateListDrawable();
        final int ring = color == ACCENT ? TEXT : ACCENT;
        s.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_checked}, shape(a, on, radius, ACCENT));
        s.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_selected}, shape(a, on, radius, ACCENT));
        s.addState(new int[]{android.R.attr.state_focused}, shape(a, color, radius, ring));
        s.addState(new int[]{android.R.attr.state_checked}, shape(a, on, radius, 0));
        s.addState(new int[]{android.R.attr.state_selected}, shape(a, on, radius, 0));
        s.addState(new int[]{}, shape(a, color, radius, color == GLASS ? GLASS_LINE : color == FIELD ? LINE : 0));
        // v0.0.4 audit: a theme-matched monochrome press ripple instead of a fixed white tint (invisible on #FFFFFF).
        // v0.3.4: the ripple mask uses the same concentric radius as the pressed pill.
        return new RippleDrawable(ColorStateList.valueOf(light ? 0x22000000 : 0x33FFFFFF), s, shape(a, 0xFFFFFFFF, radius, 0));
    }

    static Button button(Context a, LinearLayout into, String s, boolean primary) {
        final Button b = new Button(a);
        b.setText(s);
        b.setAllCaps(false);
        size(b, 16, 1.2f);
        b.setMinHeight(dp(a, 48));
        b.setMinimumHeight(dp(a, 48));
        b.setMinWidth(dp(a, 120));
        b.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 8));
        b.setSingleLine(false);
        b.setStateListAnimator(null);
        b.setElevation(0);
        look(b, primary);
        final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = into.getOrientation() == LinearLayout.VERTICAL ? dp(a, "stack".equals(into.getTag()) ? Glass.GAP_IN : Glass.GAP_GROUP) : 0;  // stacked buttons stay 8 dp apart
        if (into.getOrientation() == LinearLayout.VERTICAL) {
            // A full-width button wraps its label instead of running past the edge of a 360 dp screen.
            l.width = ViewGroup.LayoutParams.MATCH_PARENT;
            b.setMinimumWidth(0);
            b.setMinWidth(0);
        } else if ("row".equals(into.getTag())) {
            // share the row equally and wrap the label inside the half instead of being cut off at the edge
            l.width = 0;
            l.weight = 1;
            b.setMinimumWidth(0);
            b.setMinWidth(0);
        }
        into.addView(b, l);
        return b;
    }

    static void look(Button b, boolean primary) {
        if (Boolean.valueOf(primary).equals(b.getTag()) && b.getBackground() != null) return;  // refreshed every second: keep the same ripple
        b.setTag(primary);
        b.setTypeface(primary ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        // v0.0.4 audit: disabled labels stay in the pure monochrome palette (the old teal-greys were leftovers).
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{light ? 0xFF9A9A9A : 0xFF666666, primary ? ON_ACCENT : TEXT}));
        // v0.3.4: the one filled accent pill is the core CTA only; every other button is a flat ripple pill (no nested box).
        b.setBackground(press(b.getContext(), primary ? ACCENT : 0, primary ? ACCENT : GLASS, Glass.PILL_RADIUS));
    }

    /**
     * v0.5.3: the clean outlined circular ⓘ info icon that replaces the bare "?" text of help toggles — or the × close
     * icon while its help dialog is open. A pure monochrome vector (no gradient, no blur) tinted in the theme's
     * secondary text colour, and in the main text colour while selected (open). Null only when the resource is missing.
     */
    static Drawable infoIcon(Context c, boolean close) {
        if (c == null) return null;
        final Drawable src = c.getDrawable(close ? R.drawable.ic_close : R.drawable.ic_info_outline);
        if (src == null) return null;
        final Drawable d = src.mutate();
        d.setTintList(new ColorStateList(new int[][]{{android.R.attr.state_selected}, {}}, new int[]{TEXT, DIM}));
        return d;
    }

    /** A switch with its explanation as one thing to press and to read out. */
    static Switch toggle(Context a, LinearLayout into, String name, String about, boolean on) {
        final Switch w = new Switch(a);
        w.setText(two(name, about));
        size(w, 16, 1.25f);
        w.setTextColor(TEXT);
        w.setLineSpacing(0, 1.12f);
        w.setGravity(Gravity.CENTER_VERTICAL);
        w.setMinHeight(dp(a, 56));
        w.setSwitchPadding(dp(a, 16));
        w.setPadding(0, dp(a, 8), 0, dp(a, 8));
        w.setBackground(press(a, 0, 0, Glass.PILL_RADIUS));
        w.setThumbTintList(tint());
        w.setChecked(on);
        into.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return w;
    }

    /** Whether a choice counts at the moment. The system only darkens the switch a little, which looks the same as one that is on. */
    static void counts(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1 : .45f);
    }

    static CharSequence two(String name, String about) {
        if (about.isEmpty()) return name;
        final SpannableString s = new SpannableString(name + "\n" + about);
        s.setSpan(new RelativeSizeSpan(.85f), name.length() + 1, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(DIM), name.length() + 1, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** One of a few, side by side. The ids are `first`, `first` + 1 and so on, in the given order. */
    static RadioGroup choice(Context a, LinearLayout into, int first, String... names) {
        return choice(a, into, first, 16f, names);
    }

    /** Same, with a smaller text size for four chips on a 360 dp screen. */
    static RadioGroup choice(Context a, LinearLayout into, int first, float textSp, String... names) {
        final RadioGroup g = new RadioGroup(a);
        g.setOrientation(LinearLayout.HORIZONTAL);
        // v0.3.4: the same concentric translucent pill track as the floating bar (20 - 4 = 16 dp chips).
        g.setBackground(shape(a, GLASS, Glass.TRACK_RADIUS, GLASS_LINE));
        final int p = dp(a, Glass.TRACK_PAD);
        g.setPadding(p, p, p, p);
        for (int i = 0; i < names.length; ++i) {
            final RadioButton r = new RadioButton(a);
            r.setId(first + i);
            r.setText(names[i]);
            r.setButtonDrawable(null);
            r.setGravity(Gravity.CENTER);
            size(r, textSp, 1.2f);
            r.setSingleLine(false);
            r.setMinHeight(dp(a, 48));
            r.setMinimumHeight(dp(a, 48));
            r.setMinWidth(0);
            r.setMinimumWidth(0);
            r.setPadding(p, p, p, p);
            r.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ON_ACCENT, TEXT}));
            r.setBackground(press(a, 0, TEXT, Glass.innerRadius(Glass.TRACK_RADIUS, Glass.TRACK_PAD)));
            g.addView(r, new RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = dp(a, Glass.GAP_IN);
        into.addView(g, l);
        return g;
    }

    /**
     * v0.1.2: a compact monochrome summary badge (Doctor 확인/주의/미확인 counts). Strong badges are filled with the
     * theme's text colour (pure white on black, pure black on white); the others are outlined pills. Clickable with a
     * 48 dp touch height and a ripple/focus ring, and it wraps on a 360 dp phone instead of clipping.
     */
    static TextView badge(Context a, String text, boolean strong) {
        final TextView t = new TextView(a);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(false);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        size(t, 13, 1.2f);
        badgeStyle(t, strong);
        final int px = dp(a, 8), py = dp(a, 8);
        t.setPadding(px, py, px, py);
        t.setMinHeight(dp(a, 48));
        t.setMinimumHeight(dp(a, 48));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    /** Restyles a summary badge in place (e.g. the warning badge turns solid only while there is a warning). */
    static void badgeStyle(TextView t, boolean strong) {
        final Boolean was = (Boolean) t.getTag();
        if (was != null && was == strong) return;  // the screen refreshes every second: do not rebuild the ripple needlessly
        t.setTag(strong);
        t.setTextColor(strong ? ON_ACCENT : TEXT);
        // v0.3.4: a weak badge is a flat pill (no box inside the panel); only a strong badge is filled.
        t.setBackground(press(t.getContext(), strong ? TEXT : 0, strong ? TEXT : GLASS, Glass.PILL_RADIUS));
    }

    /** A vertical list of radios, one per line, for theme/language/floor/cooldown. Same look as choice(), stacked. */
    static RadioGroup radioList(Context a, LinearLayout into, int first, String... names) {
        final RadioGroup g = new RadioGroup(a);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setBackground(shape(a, GLASS, Glass.TRACK_RADIUS, GLASS_LINE));
        final int p = dp(a, Glass.TRACK_PAD);
        g.setPadding(p, p, p, p);
        for (int i = 0; i < names.length; ++i) {
            final RadioButton r = new RadioButton(a);
            r.setId(first + i);
            r.setText(names[i]);
            r.setButtonDrawable(null);
            r.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            size(r, 15, 1.2f);
            r.setSingleLine(false);
            r.setMinHeight(dp(a, 48));
            r.setPadding(dp(a, 16), p, dp(a, 16), p);
            r.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ON_ACCENT, TEXT}));
            r.setBackground(press(a, 0, TEXT, Glass.innerRadius(Glass.TRACK_RADIUS, Glass.TRACK_PAD)));
            g.addView(r, new RadioGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        final LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = dp(a, Glass.GAP_IN);
        into.addView(g, l);
        return g;
    }

    /**
     * v0.3.6: which accordions are open. v0.3.7: each fold's key is its screen + stable base (explicit key, or a hash
     * of the title) + occurrence ordinal (Vrr.foldKey), so adding or hiding an accordion never shifts another one's
     * key. The open ones are kept here across rotation, theme/language rebuilds and saved with the activity's instance
     * state (foldsSave/foldsRestore), so an open section never closes by itself.
     */
    private static final java.util.Set<String> foldsOpen = new java.util.HashSet<>();
    private static final java.util.Map<String, Integer> foldCounts = new java.util.HashMap<>();
    private static final java.util.List<Fold> folds = new java.util.ArrayList<>();
    private static String foldClass;

    /** One accordion of the current build: its stable key and the views the all-open / all-closed control acts on.
     *  v0.5.3: the header is a whole-row clickable LinearLayout (title text + chevron) instead of one text button. */
    private static final class Fold {
        final String key, title;
        final LinearLayout head;
        final TextView titleView;
        final ImageView arrow;
        final LinearLayout body;

        Fold(String key, String title, LinearLayout head, TextView titleView, ImageView arrow, LinearLayout body) {
            this.key = key;
            this.title = title;
            this.head = head;
            this.titleView = titleView;
            this.arrow = arrow;
            this.body = body;
        }
    }

    static void foldsReset() {
        foldCounts.clear();
        folds.clear();
        foldClass = null;
    }

    static java.util.ArrayList<String> foldsSave() {
        return new java.util.ArrayList<>(foldsOpen);
    }

    static void foldsRestore(java.util.ArrayList<String> saved) {
        foldsOpen.clear();
        if (saved == null) return;
        for (String k : saved) if (Vrr.validFoldKey(k)) foldsOpen.add(k);
    }

    /** Opens or closes one accordion and keeps its key in the remembered open set. */
    private static void foldSet(Fold f, boolean open) {
        if (open) foldsOpen.add(f.key); else foldsOpen.remove(f.key);
        foldShow(f, open);
    }

    /** Whether `v` sits inside `root` (an accordion body under the page that asked for the control). */
    private static boolean inside(View v, View root) {
        if (root == null) return true;
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == root) return true;
        return false;
    }

    /** v0.3.7: opens or closes every accordion on one page (the page passed to foldsBar). */
    static void foldsAll(View pageRoot, boolean open) {
        for (Fold f : folds) if (inside(f.body, pageRoot)) foldSet(f, open);
    }

    /**
     * v0.3.7: a compact row at the top of a page's accordions — "Expand all" and "Collapse all", each half the
     * width, 48 dp high, flat with the usual ripple and focus ring. QA and long pages can open or fold everything on
     * that page (and only that page) at once.
     */
    static void foldsBar(Activity a, LinearLayout page) {
        final LinearLayout row = line(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final Button open = foldAction(a, Lang.s("s_fold_all_open"));
        final Button close = foldAction(a, Lang.s("s_fold_all_close"));
        open.setOnClickListener(v -> foldsAll(page, true));
        close.setOnClickListener(v -> foldsAll(page, false));
        final LinearLayout.LayoutParams o = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        final LinearLayout.LayoutParams c = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        c.leftMargin = dp(a, Glass.GAP_IN);
        row.addView(open, o);
        row.addView(close, c);
        final LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rl.topMargin = dp(a, Glass.GAP_IN);
        page.addView(row, rl);
    }

    private static Button foldAction(Context a, String s) {
        final Button b = new Button(a);
        b.setText(s);
        b.setAllCaps(false);
        size(b, 14, 1.2f);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));
        b.setMinHeight(dp(a, 48));
        b.setMinimumHeight(dp(a, 48));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setSingleLine(false);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setTextColor(DIM);
        b.setBackground(press(a, 0, 0, Glass.PILL_RADIUS));
        return b;
    }

    /** Opens or closes an accordion row and keeps its title/state description (TalkBack), selected state and chevron in step. */
    private static void foldShow(Fold f, boolean open) {
        f.body.setVisibility(open ? View.VISIBLE : View.GONE);
        f.titleView.setText(two(f.title, Lang.s(open ? "s_fold_less" : "s_fold_more")));
        f.head.setSelected(open);
        f.head.setStateDescription(open ? Lang.s("s_fold_open") : Lang.s("s_fold_closed"));
        f.arrow.setRotation(open ? 90f : 0f);  // v0.5.3: > closed, ▾ open
    }

    /**
     * v0.5.3: the outlined chevron of an accordion header, tinted by the row's selected state (open → main text colour,
     * closed → secondary). The ImageView that holds it is never clickable or focusable, so it cannot take a tap away
     * from the header row.
     */
    static Drawable chevron(Context c) {
        if (c == null) return null;
        final Drawable src = c.getDrawable(R.drawable.ic_chevron_right);
        if (src == null) return null;
        final Drawable d = src.mutate();
        d.setTintList(new ColorStateList(new int[][]{{android.R.attr.state_selected}, {}}, new int[]{TEXT, DIM}));
        return d;
    }

    /**
     * v0.3.5: a flat accordion row under a 1 dp divider: the title on the left, "자세히 보기 ▾" on the right. It opens
     * and closes the body below it (closed to begin with, or kept open as the user left it — v0.3.6). Returns the
     * body; add its views there.
     */
    static LinearLayout fold(Context a, LinearLayout into, String title) {
        return fold(a, into, null, title);
    }

    /**
     * v0.3.7: the same accordion with an explicit stable key (language-independent; e.g. "details", "backup"). The
     * key survives rebuilds, reordering and newly added accordions; without one the title hash is the base.
     */
    static LinearLayout fold(Context a, LinearLayout into, String key, String title) {
        divider(a, into, Glass.GAP_OUT);
        // v0.5.3 (UI bug fix): the whole header row — title, empty space and the chevron, down to its bottom edge — is
        // one clickable, focusable row at least 48 dp tall. The chevron ImageView never takes clicks (not clickable,
        // not focusable, skipped by TalkBack), so a tap anywhere on the row, including on or just below the arrow,
        // opens and closes the section. Only a separate help button (its own sibling) keeps its own click.
        final LinearLayout head = line(a);
        head.setMinimumHeight(dp(a, Math.max(48, Glass.ROW_MIN_DP)));
        head.setClickable(true);
        head.setFocusable(true);
        head.setBackground(press(a, 0, 0, Glass.PILL_RADIUS));
        head.setPadding(dp(a, 0), dp(a, 8), dp(a, 8), dp(a, 8));
        final TextView headText = text(a, "", 16, TEXT);
        headText.setTypeface(Typeface.DEFAULT_BOLD);
        headText.setLineSpacing(0, 1.12f);
        headText.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(headText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final ImageView arrow = new ImageView(a);
        arrow.setImageDrawable(chevron(a));
        arrow.setClickable(false);
        arrow.setFocusable(false);
        arrow.setDuplicateParentStateEnabled(true);  // the tint follows the row's selected (open) state
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        final LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dp(a, 24), dp(a, 24));
        al.leftMargin = dp(a, 8);
        head.addView(arrow, al);
        head.setContentDescription(title);
        head.setStateDescription(Lang.s("s_fold_closed"));
        into.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final LinearLayout body = column(a);
        final String cls = a.getClass().getSimpleName();  // one counter per screen (MainActivity / PairActivity)
        if (!cls.equals(foldClass)) {
            foldClass = cls;
            foldCounts.clear();
        }
        final String base = Vrr.foldBase(key, title);
        final int ordinal = foldCounts.containsKey(base) ? foldCounts.get(base) : 0;
        foldCounts.put(base, ordinal + 1);
        final String foldKey = Vrr.foldKey(cls, base, ordinal);
        final Fold f = new Fold(foldKey, title, head, headText, arrow, body);
        folds.add(f);
        final boolean startOpen = foldsOpen.contains(foldKey);
        foldShow(f, startOpen);
        head.setOnClickListener(v -> foldSet(f, body.getVisibility() != View.VISIBLE));
        final LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = dp(a, Glass.GAP_IN);
        into.addView(body, bl);
        return body;
    }

    /** Space above a view that is already in a LinearLayout, snapped to the 4 dp grid. */
    static void gap(View v, float d) {
        ((LinearLayout.LayoutParams) v.getLayoutParams()).topMargin = dp(v, Glass.snap8(d));
    }

    private static void side(View v, float d) {
        final LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) v.getLayoutParams();
        l.leftMargin = l.rightMargin = dp(v, Glass.snap8(d));
    }

    static void show(View v, boolean on) {
        final int want = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }

    /** Only when it changed: the screens are refreshed every second, and setting the same text again makes a screen reader start over. */
    static void say(TextView t, CharSequence s) {
        if (!s.toString().contentEquals(t.getText())) t.setText(s);
    }

    static ColorStateList tint() {
        return new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ACCENT, DIM});
    }

    static void window(Activity a) {
        applyTheme(a);
        // v1.1.0 (GuardWire v0.0.2 crash): window or DecorView can be null, and getInsetsController()/the DecorView's own
        // controller throws NullPointerException before setContentView on some builds. Ask the decor view first, fall back
        // to the window, and treat every failure as "no system bar appearance yet" instead of crashing the screen.
        final android.view.Window w = a == null ? null : a.getWindow();
        final android.view.View decor = w == null ? null : w.getDecorView();
        if (w == null || decor == null) return;
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        decor.setBackgroundColor(BG);
        try {
            android.view.WindowInsetsController c = null;
            try {
                c = decor.getWindowInsetsController();
            } catch (RuntimeException | LinkageError ignored) {
            }
            if (c == null) {
                try {
                    c = w.getInsetsController();
                } catch (RuntimeException | LinkageError ignored) {
                }
            }
            if (c != null) c.setSystemBarsAppearance(light ? android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS : 0,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        } catch (RuntimeException | LinkageError ignored) {
        }
    }

    static boolean wide(Context c) {
        return c.getResources().getConfiguration().screenWidthDp >= 600;
    }

    /** One line of the connection: a mark, what it is, how it stands, and a button while something is to be done. */
    static final class Row extends LinearLayout {
        private final TextView mark, words;
        private final Button fix;
        private String was = "";

        /** `roomy`: there is width for the button beside the words; it goes below them otherwise. */
        Row(Activity a, LinearLayout into, Health.Need need, String number, boolean roomy) {
            super(a);
            setOrientation(HORIZONTAL);
            setBaselineAligned(false);
            setGravity(roomy ? Gravity.CENTER_VERTICAL : Gravity.TOP);
            setMinimumHeight(dp(a, 56));
            mark = bold(a, number, 15, DIM);
            mark.setGravity(Gravity.CENTER);
            mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(mark, new LayoutParams(dp(a, 32), dp(a, 32)));
            if (!roomy) gap(mark, 8);
            words = text(a, "", 16, TEXT);
            final LayoutParams w = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            w.leftMargin = dp(a, 16);
            w.topMargin = w.bottomMargin = dp(a, 8);
            if (roomy) {
                addView(words, w);
                fix = button(a, this, "", false);
                gap(fix, 0);
                ((LayoutParams) fix.getLayoutParams()).leftMargin = dp(a, 16);
            } else {
                final LinearLayout both = column(a);
                addView(both, w);
                both.addView(words);
                fix = button(a, both, "", false);
                gap(fix, 8);
            }
            fix.setOnClickListener(v -> Health.fix(a, need));
            into.addView(this, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void set(Health.Item i, String number) {
            final String now = i.ok + i.name + i.about + i.button + number;
            if (now.equals(was)) return;
            was = now;
            words.setText(two(i.name, i.about));
            words.setContentDescription(i.name + ", " + (i.ok ? t("됨", "done") : t("확인 필요", "needs attention")) + ". " + i.about);
            mark.setText(i.ok ? "\u2713" : number);
            mark.setTextColor(i.ok ? ON_ACCENT : number.equals("!") ? ON_ACCENT : TEXT);
            mark.setBackground(shape(getContext(), i.ok ? ACCENT : number.equals("!") ? WARN : FIELD, 16, 0));
            fix.setText(i.button);
            fix.setContentDescription(i.name + ": " + i.button);
            show(fix, !i.ok);
        }
    }

    /**
     * The picture of what the app does, and of whether it is doing it: the game's frames in white, and between them the
     * added ones, filled in while they are being added and hollow while they are not.
     */
    static final class Frames extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float fill;
        private boolean on, linked;

        Frames(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);  // the words below say it
        }

        void set(boolean linked, boolean on) {
            if (this.linked == linked && this.on == on) return;
            this.linked = linked;
            this.on = on;
            final ValueAnimator a = ValueAnimator.ofFloat(fill, on ? 1 : 0).setDuration(500);  // stays at the end value at once when the user has animations off
            a.addUpdateListener(v -> {
                fill = (float) v.getAnimatedValue();
                invalidate();
            });
            a.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            final int n = 7;
            final float gap = dp(this, 5), w = (getWidth() - gap * (n - 1)) / n, h = getHeight(), r = dp(this, 2), line = dp(this, 1.5f);
            for (int i = 0; i < n; ++i) {
                final float x = i * (w + gap);
                if (i % 2 == 0) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(linked ? TEXT : light ? 0xFFC0C0C0 : 0xFF5A5A5A);
                    c.drawRoundRect(x, 0, x + w, h, r, r, p);
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(line);
                    p.setColor(linked ? ACCENT : light ? 0xFFD0D0D0 : 0xFF3A3A3A);
                    c.drawRoundRect(x + line / 2, line / 2, x + w - line / 2, h - line / 2, r, r, p);
                    final float part = Math.max(0, Math.min(1, fill * 3 - i / 2));  // one after the other
                    if (part > 0) {
                        p.setStyle(Paint.Style.FILL);
                        c.drawRoundRect(x, h * (1 - part), x + w, h, r, r, p);
                    }
                }
            }
        }
    }

    /** A single-line or multi-line input in the app's solid theme (no system underline that clashes with white/black). */
    static EditText editText(Context a, String hint, float sp, boolean multiline) {
        final EditText e = new EditText(a);
        e.setHint(hint);
        e.setHintTextColor(DIM);
        e.setTextColor(TEXT);
        size(e, sp, 1.2f);
        e.setBackground(shape(a, GLASS, Glass.PILL_RADIUS, GLASS_LINE));
        e.setMinHeight(dp(a, 48));
        e.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 8));
        if (multiline) {
            e.setSingleLine(false);
            e.setGravity(Gravity.TOP | Gravity.START);
            e.setMinLines(5);
            e.setMaxLines(12);
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            e.setVerticalScrollBarEnabled(true);
        } else {
            e.setSingleLine(true);
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        }
        return e;
    }

    /**
     * v0.3.9 (user steering): one numeric field with everything the same rule asks for —
     * <ul>
     *   <li>a preset row (buttons) to pick a common value with one tap, when the caller gives presets;</li>
     *   <li>[−] and [+] 48 dp buttons that step one unit (a whole number in the box, even out of range, is the
     *       base, so 166 − gives 165; text that is not a number falls back to the last valid value);</li>
     *   <li>the number itself is an EditText: tap it and edit with the numeric keypad (no focus blocking);</li>
     *   <li>an empty, non-numeric or out-of-range entry shows the inline error "잘못된 값입니다 (허용 범위: …)"
     *       at once and {@link #checkForConfirm()} blocks Apply/Save until it is fixed — never a silent clamp.</li>
     * </ul>
     * Whole numbers (decimals = 0), decimals (decimals = 1..5, e.g. the 0..165 Hz rate settings) and an exact-digit
     * code (exactDigits = 6, the pairing code, leading zeros kept) are supported. Rules live in NumberField.
     */
    static final class NumberControl {
        final LinearLayout root;
        final EditText edit;
        final TextView error;
        final Button minus, plus;
        final String label;
        final double min, max, step;
        final int decimals, exactDigits;
        final String range;
        private final Activity act;
        private double value;
        private boolean valid = true;
        private boolean silent;
        private Runnable change;
        /** v0.4.0: typed text not applied yet (blank, rejected, or a valid number waiting for [설정 적용]); null when none. */
        private NumberField.Draft pending;

        NumberControl(Activity a, LinearLayout into, String label, double value, double min, double max, double step, int decimals, int exactDigits, float topGapDp) {
            this.act = a;
            this.label = label == null ? "" : label;
            this.min = min;
            this.max = max;
            this.step = step <= 0 ? 1 : step;
            this.decimals = Math.max(0, Math.min(5, decimals));
            this.exactDigits = Math.max(0, exactDigits);
            this.range = NumberField.rangeText(min, max);
            this.value = Double.isNaN(value) ? min : Math.max(min, Math.min(max, value));

            root = column(a);
            final TextView name = bold(a, this.label, 14, TEXT);
            name.setAccessibilityHeading(false);
            root.addView(name);
            gap(name, 8);

            final LinearLayout row = line(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            minus = stepButton(a, "\u2212", Lang.f("s_number_decrease", this.label));
            row.addView(minus, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));
            edit = editText(a, "", 17, false);
            edit.setGravity(Gravity.CENTER);
            edit.setSingleLine(true);
            edit.setSelectAllOnFocus(true);
            edit.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            edit.setInputType(decimals > 0
                    ? android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                    : android.text.InputType.TYPE_CLASS_NUMBER);
            edit.setContentDescription(this.label);
            edit.setText(format(this.value));
            final LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, dp(a, 48), 1);
            elp.leftMargin = dp(a, 8);
            elp.rightMargin = dp(a, 8);
            row.addView(edit, elp);
            plus = stepButton(a, "+", Lang.f("s_number_increase", this.label));
            row.addView(plus, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));
            root.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            error = Ui.text(a, "", 13, WARN);
            error.setTypeface(Typeface.DEFAULT_BOLD);
            error.setLineSpacing(0, 1.15f);
            error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            error.setVisibility(View.GONE);
            root.addView(error, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            minus.setOnClickListener(v -> stepBy(-this.step));
            plus.setOnClickListener(v -> stepBy(this.step));
            edit.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable s) {
                    if (silent) return;
                    final String raw = s == null ? "" : s.toString();
                    validate(raw, true);
                    // v0.4.0: keep the typed text as a pending draft while it is not applied — always for a blank or
                    // rejected entry, and for a valid number in a field that only [설정 적용]/[등록] writes (no change
                    // callback). A valid entry of a field whose change saves it at once (cooldown) is applied, not a draft.
                    pending = valid && change != null ? null : NumberField.draft(raw, min, max, decimals, exactDigits);
                }
            });
            final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (topGapDp > 0) lp.topMargin = dp(a, Glass.snap8(topGapDp));
            into.addView(root, lp);
        }

        private Button stepButton(Activity a, String glyph, String description) {
            final Button b = new Button(a);
            b.setText(glyph);
            b.setAllCaps(false);
            size(b, 18, 1.2f);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setMinHeight(dp(a, 48));
            b.setMinimumHeight(dp(a, 48));
            b.setMinWidth(dp(a, 48));
            b.setMinimumWidth(dp(a, 48));
            b.setPadding(0, 0, 0, 0);
            b.setStateListAnimator(null);
            b.setElevation(0);
            look(b, false);
            b.setContentDescription(description);
            return b;
        }

        /** Fires {@code r} after every valid change (text, stepper or preset). */
        void setOnChange(Runnable r) {
            change = r;
        }

        /** Adds a row of one-tap preset values (e.g. 0 · 60 · 90 · 120 · 165 Hz). */
        void presets(String[] names, double... values) {
            if (values == null || values.length == 0) return;
            final Activity a = act;
            final LinearLayout row = line(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < values.length; ++i) {
                final double v = values[i];
                final Button b = new Button(a);
                b.setText(names != null && i < names.length ? names[i] : format(v));
                b.setAllCaps(false);
                size(b, 13, 1.2f);
                b.setMinHeight(dp(a, 48));
                b.setMinimumHeight(dp(a, 48));
                b.setMinWidth(0);
                b.setMinimumWidth(0);
                b.setPadding(dp(a, 4), 0, dp(a, 4), 0);
                b.setSingleLine(false);
                b.setGravity(Gravity.CENTER);
                b.setStateListAnimator(null);
                b.setElevation(0);
                look(b, false);
                b.setOnClickListener(view -> applyValue(v, true));
                final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(a, 48), 1);
                if (i > 0) lp.leftMargin = dp(a, 8);
                row.addView(b, lp);
            }
            final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(a, 8);
            root.addView(row, lp);
            // keep the error line and the input above the preset row: move it back to sit right under the input row
            root.removeView(error);
            root.addView(error, root.indexOfChild(row), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private String format(double v) {
            if (exactDigits > 0) {
                final StringBuilder b = new StringBuilder(String.valueOf(Math.round(v)));
                while (b.length() < exactDigits) b.insert(0, '0');
                return b.toString();
            }
            if (decimals > 0) return NumberField.formatDecimal(v);
            return String.valueOf(Math.round(v));
        }

        private void stepBy(double delta) {
            final String raw = edit.getText() == null ? "" : edit.getText().toString();
            final double next;
            if (exactDigits > 0) {
                final int parsed = NumberField.parseWhole(raw);
                final int base = parsed == Integer.MIN_VALUE || raw.trim().length() != exactDigits ? (int) Math.round(value) : parsed;
                next = NumberField.step(base, (int) delta, (int) min, (int) max);
            } else if (decimals > 0) {
                next = NumberField.stepDecimal(raw, value, delta, min, max, decimals);
            } else {
                next = NumberField.stepFromText(raw, (int) Math.round(value), (int) delta, (int) min, (int) max);
            }
            applyValue(next, true);
        }

        /** Sets the field (stepper, preset, or a read from the device) without showing an error. */
        void applyValue(double v, boolean notify) {
            final double safe = Double.isNaN(v) ? min : v;  // v0.4.0 audit: a NaN never reaches the box (0 or empty text before)
            final double cl = Math.max(min, Math.min(max, safe));
            value = cl;
            valid = true;
            silent = true;
            edit.setText(format(cl));
            edit.setSelection(edit.getText().length());
            silent = false;
            error.setVisibility(View.GONE);
            // v0.4.0: a stepper or preset click in a field that a separate Apply button writes is still a pending draft.
            pending = notify && change == null ? NumberField.draft(edit.getText().toString(), min, max, decimals, exactDigits) : null;
            if (notify && change != null) change.run();
        }

        /** Empties the box without an error (a field with nothing typed yet: the error appears on typing or confirm). */
        void clearSilently() {
            silent = true;
            edit.setText("");
            silent = false;
            error.setVisibility(View.GONE);
            valid = false;
            pending = null;
        }

        /** Replaces the text as the device reported it (may be invalid — then the error shows and Apply is blocked). */
        void setText(String raw) {
            pending = null;  // v0.4.0: a value read from the device replaces any pending draft
            silent = true;
            edit.setText(raw == null ? "" : raw);
            final android.text.Editable e = edit.getText();
            if (e != null) edit.setSelection(e.length());
            silent = false;
            validate(raw == null ? "" : raw);
        }

        /**
         * v0.4.0 (cross-patch with PadCTS v1.3.0 Draft): puts a pending typed draft back on screen without firing the
         * change callback — a draft is shown with its inline error (rebuilt in the current language) and never applied.
         */
        void restoreDraft(String raw) {
            pending = NumberField.draft(raw, min, max, decimals, exactDigits);
            silent = true;
            edit.setText(pending.text);
            final android.text.Editable e = edit.getText();
            if (e != null) edit.setSelection(e.length());
            silent = false;
            validate(pending.text, false);
        }

        /** v0.4.0: the typed text not applied yet (blank, rejected, or a valid number waiting for [설정 적용]), or null. */
        NumberField.Draft draft() {
            return pending;
        }

        /** v0.4.0: drops the pending draft (after the value was applied, re-read or restored). */
        void clearDraft() {
            pending = null;
        }

        private void validate(String raw) {
            validate(raw, true);
        }

        private void validate(String raw, boolean notify) {
            final int st = NumberField.stateOf(raw, min, max, decimals, exactDigits);
            if (st == NumberField.STATE_VALID) {
                final double parsed = exactDigits > 0 ? NumberField.parseWhole(raw)
                        : decimals > 0 ? NumberField.parseDecimal(raw, decimals) : NumberField.parseWhole(raw);
                if (!Double.isNaN(parsed)) {
                    value = parsed;
                    valid = true;
                    error.setVisibility(View.GONE);
                    if (notify && change != null) change.run();
                    return;
                }
            }
            valid = false;
            error.setText(st == NumberField.STATE_EMPTY ? NumberField.requiredText(label, range) : NumberField.errorText(label, range));
            error.setVisibility(View.VISIBLE);
        }

        /** True only when the text currently shown is valid (a whole/decimal number in range, or a 6-digit code). */
        boolean isValid() {
            return valid;
        }

        /**
         * Re-checks the text shown right now, shows the inline error when it is not valid and returns false — the
         * Apply/Save button calls this first so an out-of-range entry can never be applied.
         */
        boolean checkForConfirm() {
            validate(edit.getText() == null ? "" : edit.getText().toString());
            return valid;
        }

        /** Re-validates without firing the change callback (for a confirm button that shows a toast itself). */
        boolean peekValid() {
            final String raw = edit.getText() == null ? "" : edit.getText().toString();
            return NumberField.stateOf(raw, min, max, decimals, exactDigits) == NumberField.STATE_VALID;
        }

        int intValue() {
            return (int) Math.round(value);
        }

        double decimalValue() {
            return value;
        }

        String text() {
            return edit.getText() == null ? "" : edit.getText().toString().trim();
        }

        /** The inline error line currently shown ("… — 잘못된 값입니다 (허용 범위: …)"), or "" when valid. */
        String errorText() {
            return error.getVisibility() == View.VISIBLE ? String.valueOf(error.getText()) : "";
        }

        void setEnabled(boolean on) {
            edit.setEnabled(on);
            minus.setEnabled(on);
            plus.setEnabled(on);
            counts(minus, on);
            counts(plus, on);
        }
    }

    /** Adds a numeric field to {@code into} and returns its control (see {@link NumberControl}). */
    static NumberControl numberControl(Activity a, LinearLayout into, String label, double value, double min, double max, double step, int decimals, int exactDigits, float topGapDp) {
        return new NumberControl(a, into, label, value, min, max, step, decimals, exactDigits, topGapDp);
    }

    // ---- dialogs: pure opaque #FFFFFF/#000000, capped height, scrolling body, fixed bottom buttons ----

    /** A confirmation or message dialog in the app's colours. */
    static Dialog dialog(Activity a, String title, CharSequence message, String positive, Runnable onPositive, String negative) {
        return dialogView(a, title, message, null, positive, onPositive, negative);
    }

    /**
     * v0.5.4: a dialog with one extra neutral action beside the positive one (the download detail dialog's
     * [다시 받기]). Below 480 dp the three buttons stack full width (each stays a 48 dp target and a long label wraps),
     * at 480 dp and above they share one row equally.
     */
    static Dialog dialogAction(Activity a, String title, CharSequence message, String positive, Runnable onPositive,
            String negative, String extra, Runnable onExtra) {
        return dialogView(a, title, message, null, positive, onPositive, negative, false, extra, onExtra);
    }

    /** v0.5.9: a message dialog whose body can be hand-selected (setTextIsSelectable) in addition to [positive]. */
    static Dialog dialogSelectable(Activity a, String title, CharSequence message, String positive, Runnable onPositive,
            String negative) {
        return dialogViewCore(a, title, message, null, positive, onPositive, negative, false, null, null, true);
    }

    /**
     * v0.5.9: like dialogAction with a selectable body — the download detail bodies can be selected by hand as well
     * as copied with [복사]. Button order stays [extra] · [negative] · [positive].
     */
    static Dialog dialogActionSelectable(Activity a, String title, CharSequence message, String positive, Runnable onPositive,
            String negative, String extra, Runnable onExtra) {
        return dialogViewCore(a, title, message, null, positive, onPositive, negative, false,
                extra == null ? null : new String[]{extra}, onExtra == null ? null : new Runnable[]{onExtra}, true);
    }

    /**
     * v0.5.9: a message dialog with its buttons in the given order — labels[i] runs actions[i] (a null action only
     * closes), primaryIndex gets the primary style. Four or more buttons always stack in one column; three stack on a
     * narrow phone. The message body is selectable when asked.
     */
    static Dialog dialogButtons(Activity a, String title, CharSequence message, String[] labels, Runnable[] actions,
            int primaryIndex, boolean selectable) {
        return dialogButtons(a, title, message, labels, actions, primaryIndex, selectable, null);
    }

    /**
     * v0.6.4: the same ordered button list with an optional TalkBack description per button (descriptions[i] for
     * labels[i]; null keeps the button label itself). The [기록 요약] failure-class shortcuts use it so the spoken
     * text says it applies a filter and carries the count badge.
     */
    static Dialog dialogButtons(Activity a, String title, CharSequence message, String[] labels, Runnable[] actions,
            int primaryIndex, boolean selectable, String[] descriptions) {
        final LinearLayout body = column(a);
        if (message != null && message.length() > 0) {
            final TextView m = text(a, message.toString(), 16, TEXT);
            m.setLineSpacing(0, 1.15f);
            if (selectable) m.setTextIsSelectable(true);
            body.addView(m, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return showButtons(a, title, body, labels, actions, primaryIndex, false, descriptions, true);
    }

    /** A dialog with a message and/or a custom view in the scrolling body. */
    static Dialog dialogView(Activity a, String title, CharSequence message, View content, String positive, Runnable onPositive, String negative) {
        return dialogView(a, title, message, content, positive, onPositive, negative, false);
    }

    /**
     * v0.3.9 (cross-patch with PadCTS v1.2.8): a ? help dialog whose body is an accessibility live region, so
     * TalkBack reads the glossary explanation out as soon as the ? button opens it (the title is the pane title).
     */
    static Dialog dialogHelp(Activity a, String title, CharSequence message, String positive, Runnable onPositive, String negative) {
        return dialogView(a, title, message, null, positive, onPositive, negative, true);
    }

    static Dialog dialogView(Activity a, String title, CharSequence message, View content, String positive, Runnable onPositive, String negative, boolean live) {
        return dialogView(a, title, message, content, positive, onPositive, negative, live, null, null);
    }

    static Dialog dialogView(Activity a, String title, CharSequence message, View content, String positive, Runnable onPositive, String negative, boolean live, String extra, Runnable onExtra) {
        return dialogViewCore(a, title, message, content, positive, onPositive, negative, live,
                extra == null ? null : new String[]{extra}, onExtra == null ? null : new Runnable[]{onExtra}, false);
    }

    /**
     * v0.6.4: like dialogView, but the primary button is shown disabled (dimmed, no click action) — the update dialog
     * uses it when the pre-install check already knows the waiting APK cannot be installed (signer · downgrade ·
     * package · minSdk above the device · same versionCode), with the reason in the body.
     */
    static Dialog dialogViewPrimaryDisabled(Activity a, String title, CharSequence message, View content, String positive, String negative) {
        return dialogViewCore(a, title, message, content, positive, null, negative, false, null, null, false, false);
    }

    private static Dialog dialogViewCore(Activity a, String title, CharSequence message, View content, String positive, Runnable onPositive, String negative, boolean live, String[] extras, Runnable[] extraActions, boolean selectable) {
        return dialogViewCore(a, title, message, content, positive, onPositive, negative, live, extras, extraActions, selectable, true);
    }

    private static Dialog dialogViewCore(Activity a, String title, CharSequence message, View content, String positive, Runnable onPositive, String negative, boolean live, String[] extras, Runnable[] extraActions, boolean selectable, boolean primaryEnabled) {
        final LinearLayout body = column(a);
        if (message != null && message.length() > 0) {
            final TextView m = text(a, message.toString(), 16, TEXT);
            m.setLineSpacing(0, 1.15f);
            if (selectable) m.setTextIsSelectable(true);  // v0.5.9: the detail body can be selected by hand
            if (live) {
                m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                m.setFocusable(true);
            }
            body.addView(m, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (content != null) {
            final LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (body.getChildCount() > 0) cl.topMargin = dp(a, 12);
            body.addView(content, cl);
        }
        return show(a, title, body, positive, onPositive, negative, extras, extraActions, primaryEnabled);
    }

    /** A list of choices in the same dialog shell (licence texts, etc.). */
    static Dialog list(Activity a, String title, String[] items, java.util.function.IntConsumer onPick, String negative) {
        final LinearLayout body = column(a);
        final Dialog[] dlg = new Dialog[1];
        for (int i = 0; i < items.length; ++i) {
            final int k = i;
            final Button b = button(a, body, items[i], false);
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            b.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 8));
            b.setOnClickListener(v -> {
                if (dlg[0] != null) dlg[0].dismiss();
                if (onPick != null) onPick.accept(k);
            });
        }
        final Dialog d = show(a, title, body, null, null, negative);
        dlg[0] = d;
        return d;
    }

    private static Dialog show(Activity a, String title, LinearLayout body, String positive, Runnable onPositive, String negative) {
        return show(a, title, body, positive, onPositive, negative, null, null, true);
    }

    private static Dialog show(Activity a, String title, LinearLayout body, String positive, Runnable onPositive, String negative,
            String[] extras, Runnable[] extraActions, boolean primaryEnabled) {
        final java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        final java.util.ArrayList<Runnable> actions = new java.util.ArrayList<>();
        if (extras != null) {
            for (int i = 0; i < extras.length; ++i) {
                if (extras[i] == null) continue;
                labels.add(extras[i]);
                actions.add(extraActions != null && i < extraActions.length ? extraActions[i] : null);
            }
        }
        if (negative != null) {
            labels.add(negative);
            actions.add(null);
        }
        int primary = -1;
        if (positive != null) {
            primary = labels.size();
            labels.add(positive);
            actions.add(onPositive);
        }
        return showButtons(a, title, body, labels.toArray(new String[0]), actions.toArray(new Runnable[0]), primary, false,
                null, primaryEnabled);
    }

    /** v0.5.9: one dialog shell for every ordered button list (2, 3 or 4+ buttons). */
    private static Dialog showButtons(Activity a, String title, LinearLayout body, String[] labels, Runnable[] actions,
            int primaryIndex, boolean forceStacked) {
        return showButtons(a, title, body, labels, actions, primaryIndex, forceStacked, null, true);
    }

    /**
     * v0.6.4: the same shell with optional per-button TalkBack descriptions and a disabled primary button
     * (dimmed, no click listener) for a dialog whose action is already known to be unavailable.
     */
    private static Dialog showButtons(Activity a, String title, LinearLayout body, String[] labels, Runnable[] actions,
            int primaryIndex, boolean forceStacked, String[] descriptions, boolean primaryEnabled) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int pad = dp(a, 18);
        final boolean hasTitle = title != null && !title.isEmpty();
        final LinearLayout root = column(a);
        root.setBackgroundColor(CARD);
        root.setPadding(pad, dp(a, 16), pad, dp(a, 16));
        TextView titleView = null;
        if (hasTitle) {
            final TextView t = bold(a, title, 18, TEXT);
            t.setAccessibilityHeading(true);
            root.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            titleView = t;
        }
        final ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setDefaultFocusHighlightEnabled(false);
        scroll.addView(body, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final int top = hasTitle ? dp(a, 16) : 0;
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final LinearLayout.LayoutParams slp = (LinearLayout.LayoutParams) scroll.getLayoutParams();
        slp.topMargin = top;

        final LinearLayout buttons = line(a);
        buttons.setTag("row");
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        final Dialog[] self = new Dialog[1];
        final int n = labels == null ? 0 : labels.length;
        if (n > 0) {
            // v0.5.4: three buttons — stacked full width on a narrow phone, one equal row on a wider screen.
            // v0.5.9: four or more buttons always stay in one stacked column — never a cramped row.
            final boolean stacked = n >= 4 || forceStacked
                    || (n >= 3 && a.getResources().getConfiguration().screenWidthDp < 480);
            buttons.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            buttons.setTag(stacked ? "stack" : "row");
            for (int i = 0; i < n; ++i) {
                final Runnable run = actions != null && i < actions.length ? actions[i] : null;
                final boolean disabled = i == primaryIndex && !primaryEnabled;
                final Button b = button(a, buttons, labels[i], i == primaryIndex);
                if (buttons.getChildCount() > 0 && buttons.getOrientation() == LinearLayout.HORIZONTAL) sep(b, 8);
                if (descriptions != null && i < descriptions.length && descriptions[i] != null
                        && !descriptions[i].isEmpty()) {
                    b.setContentDescription(descriptions[i]);
                }
                if (disabled) {
                    b.setEnabled(false);
                    b.setAlpha(.45f);
                } else {
                    b.setOnClickListener(v -> {
                        if (self[0] != null) self[0].dismiss();
                        if (run != null) run.run();
                    });
                }
            }
            root.addView(buttons, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            gap(buttons, 12);
        }
        d.setContentView(root);
        d.setCanceledOnTouchOutside(true);
        d.show();
        self[0] = d;

        final int screenW = a.getResources().getDisplayMetrics().widthPixels;
        final int screenH = a.getResources().getDisplayMetrics().heightPixels;
        int width = Math.min(screenW - dp(a, 24), dp(a, 520));
        if (width < dp(a, 200)) width = screenW;
        final int innerW = Math.max(dp(a, 160), width - pad * 2);
        // One measure pass for the body's natural height (skipped for very long text, which always caps);
        // the body is capped so the buttons stay on screen.
        final int natural;
        if (body.getChildCount() == 1 && body.getChildAt(0) instanceof TextView
                && ((TextView) body.getChildAt(0)).getText().length() > 4000) {
            natural = Integer.MAX_VALUE;
        } else {
            body.measure(View.MeasureSpec.makeMeasureSpec(innerW, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            natural = body.getMeasuredHeight();
        }
        // v0.6.2 (NextStop v0.1.39 · PayCal v0.6.7 · PadCTS v1.3.22 parity): the dialog box keeps the 85 % screen-height
        // budget, but a tall fixed part (five or six stacked buttons, large fonts) must never push the bottom button
        // off the screen — DialogFit.boxCapPx lets the box grow to chrome + minimum scroll exactly in that case.
        final int titleH;
        if (hasTitle && titleView != null) {
            titleView.measure(View.MeasureSpec.makeMeasureSpec(innerW, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            titleH = titleView.getMeasuredHeight();
        } else {
            titleH = 0;
        }
        int buttonsH = 0;
        if (n > 0) {
            buttons.measure(View.MeasureSpec.makeMeasureSpec(innerW, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            buttonsH = buttons.getMeasuredHeight();
        }
        final int chrome = DialogFit.chromeHeightPx(dp(a, 32),
                (hasTitle ? titleH + top : 0) + (n > 0 ? dp(a, 12) + buttonsH : 0));
        final int budget = DialogFit.budgetPx(screenH);
        final int scrollMax = DialogFit.scrollMaxHeightPx(budget, chrome, dp(a, DialogFit.MIN_SCROLL_DP));
        final int boxCap = DialogFit.boxCapPx(budget, chrome, scrollMax);
        final int softCap = Math.round(screenH * 0.55f);  // long bodies keep scrolling at about half the screen
        final int maxBody = Math.max(dp(a, 24), Math.min(softCap, boxCap - chrome));
        final int bodyH = Math.max(dp(a, 24), Math.min(natural, maxBody));
        final LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, bodyH);
        flp.topMargin = top;
        scroll.setLayoutParams(flp);
        final Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(CARD));
            final WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = width;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.CENTER;
            lp.dimAmount = 0.55f;
            lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            w.setAttributes(lp);
            w.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    private Ui() {
    }
}
