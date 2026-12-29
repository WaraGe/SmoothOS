package dev.warage.smoothos;

import java.util.Locale;

/**
 * v0.3.9 (user steering: "눌려서 숫자편집도 가능하게해야해", "13월이나 32일 이상눌리면 잘못됬다고 알려줘야하고"):
 * pure-Java rules for every numeric field in SmoothOS — the four refresh-rate settings values
 * (peak/min/user 0..165 with up to 5 decimals, oplus 0..7), the re-vote cooldown (5..600 s), the pairing port
 * (1..65535) and the 6-digit pairing code. No Android imports, so every edge is covered on the desktop JVM
 * (VrrTest v039).
 *
 * A direct keypad entry is never silently clamped: {@link #stateWhole}/{@link #stateDecimal} classify the text
 * and the UI shows an explicit inline error "잘못된 값입니다 (허용 범위: …)" and blocks Apply/Save until it is
 * fixed. Only an explicit [−]/[+] stepper click (one unit) uses {@link #stepWhole}/{@link #stepDecimal}, which
 * corrects an out-of-range whole number in the field first (166 − 1 in 0..165 gives 165) and clamps to the range.
 */
final class NumberField {
    private NumberField() {
    }

    static final int STATE_EMPTY = 0;
    static final int STATE_VALID = 1;
    /** Not a number at all (letters, symbols, a bare minus, too many digits, a dangling dot, too many decimals). */
    static final int STATE_INVALID = 2;
    /** A number outside the allowed range (e.g. 166 Hz, 8 for the oplus code, or a negative value). */
    static final int STATE_RANGE = 3;

    /** Longest whole-number text accepted (6 digits: enough for the 6-digit pairing code 000000..999999). */
    static final int MAX_DIGITS = 6;
    /** Longest whole part of a decimal value (4 digits: enough for 165 and to classify 1000 as out of range). */
    static final int MAX_INT_DIGITS = 4;
    /** Rates may carry up to 5 decimals (ColorOS writes 120.00001). */
    static final int MAX_DECIMALS = 5;
    private static final int NO_WHOLE = Integer.MIN_VALUE;

    /**
     * Strictly parses a whole-number string: trimmed, ASCII digits only, optional leading '-' (so a negative
     * number is classified as out of range rather than invalid), at most {@link #MAX_DIGITS} digits. Returns
     * {@link Integer#MIN_VALUE} when the text is not a whole number.
     */
    static int parseWhole(String raw) {
        if (raw == null) return NO_WHOLE;
        final String s = raw.trim();
        if (s.isEmpty()) return NO_WHOLE;
        int i = 0;
        boolean neg = false;
        if (s.charAt(0) == '-') {
            neg = true;
            i = 1;
            if (s.length() == 1) return NO_WHOLE;
        }
        if (s.length() - i > MAX_DIGITS) return NO_WHOLE;
        int v = 0;
        for (; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c < '0' || c > '9') return NO_WHOLE;
            v = v * 10 + (c - '0');
        }
        return neg ? -v : v;
    }

    /** Classifies a whole-number text against [min, max]: EMPTY / VALID / INVALID / RANGE. */
    static int stateWhole(String raw, int min, int max) {
        if (raw == null || raw.trim().isEmpty()) return STATE_EMPTY;
        final String s = raw.trim();
        final int k = s.charAt(0) == '-' ? 1 : 0;
        if (s.length() - k > 1 && s.charAt(k) == '0') return STATE_INVALID;  // leading zero refused ("01"), like validSettingValue
        final int v = parseWhole(raw);
        if (v == NO_WHOLE) return STATE_INVALID;
        if (max < min) return STATE_INVALID;
        if (v < min || v > max) return STATE_RANGE;
        return STATE_VALID;
    }

    /** True only when the text is a whole number inside [min, max] — what a confirm may apply. */
    static boolean validWhole(String raw, int min, int max) {
        return stateWhole(raw, min, max) == STATE_VALID;
    }

    /** A 6-digit pairing code: exactly six ASCII digits (leading zeros allowed), 000000..999999. */
    static int stateCode(String raw) {
        if (raw == null || raw.trim().isEmpty()) return STATE_EMPTY;
        final String s = raw.trim();
        if (s.length() != 6) return STATE_RANGE;
        for (int i = 0; i < s.length(); ++i) {
            final char c = s.charAt(i);
            if (c < '0' || c > '9') return STATE_INVALID;
        }
        return STATE_VALID;
    }

    /** Clamps a whole number to [min, max] (used by the −/+ stepper, never for an out-of-range text). */
    static int clampInt(int value, int min, int max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, value));
    }

    /** One stepper click: move by {@code delta} and clamp to [min, max]. */
    static int step(int current, int delta, int min, int max) {
        final long next = (long) current + delta;
        if (max < min) return min;
        return (int) Math.max(min, Math.min(max, next));
    }

    /**
     * One stepper click from the text currently shown. A whole number in the field (even when it is out of
     * range, e.g. 166 in 0..165) is the base, so pressing − corrects 166 to 165; text that is not a number at
     * all falls back to the last valid value. The result is always clamped into [min, max] because a stepper
     * click is an explicit one-unit adjustment.
     */
    static int stepFromText(String raw, int fallback, int delta, int min, int max) {
        final int parsed = parseWhole(raw);
        final int base = parsed == NO_WHOLE ? fallback : parsed;
        return step(base, delta, min, max);
    }

    /**
     * Strictly parses a decimal string (ASCII digits, one optional dot, no exponent, no leading zeros except
     * "0", at most {@link #MAX_INT_DIGITS} whole digits and at most {@code maxDecimals} decimals, optional
     * leading '-' so negatives classify as out of range). Returns NaN when the text is not a number.
     */
    static double parseDecimal(String raw, int maxDecimals) {
        if (raw == null) return Double.NaN;
        final String s = raw.trim();
        if (s.isEmpty()) return Double.NaN;
        int i = 0;
        boolean neg = false;
        if (s.charAt(0) == '-') {
            neg = true;
            i = 1;
            if (s.length() == 1) return Double.NaN;
        }
        final int dot = s.indexOf('.', i);
        if (dot >= 0 && s.indexOf('.', dot + 1) >= 0) return Double.NaN;  // two dots
        final String whole = dot < 0 ? s.substring(i) : s.substring(i, dot);
        final String frac = dot < 0 ? "" : s.substring(dot + 1);
        if (whole.isEmpty() || whole.length() > MAX_INT_DIGITS) return Double.NaN;
        if (whole.length() > 1 && whole.charAt(0) == '0') return Double.NaN;
        for (int k = 0; k < whole.length(); ++k) {
            final char c = whole.charAt(k);
            if (c < '0' || c > '9') return Double.NaN;
        }
        if (dot >= 0) {
            if (frac.isEmpty() || frac.length() > Math.max(0, maxDecimals)) return Double.NaN;
            for (int k = 0; k < frac.length(); ++k) {
                final char c = frac.charAt(k);
                if (c < '0' || c > '9') return Double.NaN;
            }
        }
        try {
            return Double.parseDouble((neg ? "-" : "") + whole + (frac.isEmpty() ? "" : "." + frac));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** Classifies a decimal text against [min, max] with at most {@code maxDecimals} decimals. */
    static int stateDecimal(String raw, double min, double max, int maxDecimals) {
        if (raw == null || raw.trim().isEmpty()) return STATE_EMPTY;
        final double v = parseDecimal(raw, maxDecimals);
        if (Double.isNaN(v)) return STATE_INVALID;
        if (max < min) return STATE_INVALID;
        if (v < min || v > max) return STATE_RANGE;
        return STATE_VALID;
    }

    /** True only when the text is a decimal number inside [min, max]. */
    static boolean validDecimal(String raw, double min, double max, int maxDecimals) {
        return stateDecimal(raw, min, max, maxDecimals) == STATE_VALID;
    }

    /** Rounds to the decimal digits a field keeps (kills 0.1 + 1 = 1.1000000000000001 artefacts). */
    static double roundTo(double v, int decimals) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return v;
        final int d = Math.max(0, Math.min(9, decimals));
        final double p = Math.pow(10, d);
        return Math.round(v * p) / p;
    }

    /** One stepper click for a decimal field: a number in the field (even out of range) is the base. */
    static double stepDecimal(String raw, double fallback, double delta, double min, double max, int decimals) {
        final double parsed = parseDecimal(raw, decimals);
        double base = Double.isNaN(parsed) ? fallback : parsed;
        if (Double.isNaN(base) || Double.isInfinite(base)) base = min;
        double next = roundTo(base + delta, decimals);
        if (max < min) return min;
        if (Double.isNaN(next)) return min;
        if (next < min) next = min;
        if (next > max) next = max;
        return roundTo(next, decimals);
    }

    /** Prints a number with at most 5 decimals, without a trailing ".0" ("120", "120.5", "120.00001"). */
    static String formatDecimal(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "";
        final double r = roundTo(v, MAX_DECIMALS);
        if (r == Math.rint(r) && Math.abs(r) < 1e9) return String.valueOf((long) r);
        String s = String.format(Locale.ROOT, "%.5f", r);
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') --end;
        if (end > 0 && s.charAt(end - 1) == '.') --end;
        return s.substring(0, end);
    }

    /** "0~165" / "0~7" / "1~65535" / "5~600": the allowed range shown in the error line. */
    static String rangeText(double min, double max) {
        return formatDecimal(min) + "~" + formatDecimal(max);
    }

    /**
     * v0.3.9: the explicit error line shown the moment a direct entry is non-numeric or out of range —
     * "peak_refresh_rate (상한) — 잘못된 값입니다 (허용 범위: 0~165)". Never a silent clamp.
     */
    static String errorText(String label, String range) {
        return Lang.f("s_number_invalid_range", label == null ? "" : label, range == null ? "" : range);
    }

    /** Error line for a blank field (asks for a value and states the range). */
    static String requiredText(String label, String range) {
        return Lang.f("s_number_required", label == null ? "" : label, range == null ? "" : range);
    }
}
