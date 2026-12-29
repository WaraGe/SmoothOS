package dev.warage.smoothos;

import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * v0.4.7 (cross-patch with PadCTS v1.3.7 / PadGuard v0.3.0 / PayCal SafePrefs): the one type-safe entry point for
 * every SmoothOS SharedPreferences read.
 *
 * <p>Android's {@code getInt} / {@code getLong} / {@code getBoolean} / {@code getString} throw a
 * {@code ClassCastException} when the stored value has another type (a restored or hand-edited preferences file, or
 * a key that once held a different type). Every getter here reads through {@code getAll()} and checks
 * {@code instanceof}, so a missing or wrong-typed key returns the caller's default and never throws:
 * <ul>
 *   <li>{@code getInt}: {@code Integer} or an in-range {@code Long}; {@code getLong}: {@code Long} or
 *       {@code Integer};</li>
 *   <li>{@code getBoolean}: {@code Boolean} only; {@code getString}: {@code String} only;</li>
 *   <li>{@code getStringSet}: a {@code Set} whose every element is a {@code String} (a copy is returned; one foreign
 *       element makes the whole set untrusted); {@code getFloat}: a finite {@code Float} (or in-range Integer/Long).</li>
 * </ul>
 * Link.init, ColorOs.prefs, Update.prefs/popupOn/setPopup, PairActivity.prefs and Ui.prefs pass their object through
 * {@link #of(SharedPreferences)}; VrrTest v047 pins the rules and checks every {@code getSharedPreferences} call in
 * app/src goes through {@code SafePrefs.of}. The static {@code ...Of(Map, ...)} rules are pure Java so the JVM test
 * needs no Android runtime.
 */
final class SafePrefs implements SharedPreferences {
    private final SharedPreferences base;

    private SafePrefs(SharedPreferences base) {
        this.base = base;
    }

    /** v0.4.7: wraps one preferences object; null stays null and an already wrapped one is returned as is. */
    static SharedPreferences of(SharedPreferences base) {
        if (base == null || base instanceof SafePrefs) return base;
        return new SafePrefs(base);
    }

    private Map<String, ?> all() {
        try {
            final Map<String, ?> m = base.getAll();
            return m == null ? Collections.emptyMap() : m;
        } catch (RuntimeException e) {
            return Collections.emptyMap();
        }
    }

    // ------------------------------------------------------------------ pure rules over one getAll() snapshot

    /** Stored integer: Integer, or an int-range Long. Anything else gives the fallback. */
    static int intOf(Map<String, ?> all, String key, int fallback) {
        if (all == null || key == null) return fallback;
        final Object v = all.get(key);
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof Long) {
            final long l = (Long) v;
            if (l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) return (int) l;
        }
        return fallback;
    }

    /** Stored long: Long, or an Integer. Anything else gives the fallback. */
    static long longOf(Map<String, ?> all, String key, long fallback) {
        if (all == null || key == null) return fallback;
        final Object v = all.get(key);
        if (v instanceof Long) return (Long) v;
        if (v instanceof Integer) return ((Integer) v).longValue();
        return fallback;
    }

    /** Stored boolean: Boolean only. */
    static boolean boolOf(Map<String, ?> all, String key, boolean fallback) {
        if (all == null || key == null) return fallback;
        final Object v = all.get(key);
        return v instanceof Boolean ? (Boolean) v : fallback;
    }

    /** Stored string: String only. */
    static String stringOf(Map<String, ?> all, String key, String fallback) {
        if (all == null || key == null) return fallback;
        final Object v = all.get(key);
        return v instanceof String ? (String) v : fallback;
    }

    /** Stored float: a finite Float (or an Integer / small Long). NaN, infinity and other types give the fallback. */
    static float floatOf(Map<String, ?> all, String key, float fallback) {
        if (all == null || key == null) return fallback;
        final Object v = all.get(key);
        if (v instanceof Float) {
            final float f = (Float) v;
            return Float.isNaN(f) || Float.isInfinite(f) ? fallback : f;
        }
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof Long) {
            final long l = (Long) v;
            if (l >= -(1L << 24) && l <= (1L << 24)) return (float) l;
        }
        return fallback;
    }

    /** Stored string set: a Set of Strings only; returns a fresh copy, or the fallback (null when the caller asks). */
    static Set<String> stringSetOf(Map<String, ?> all, String key, Set<String> fallback) {
        if (all == null || key == null || !(all.get(key) instanceof Set)) return fallback;
        final Set<String> out = new HashSet<>();
        for (Object x : (Set<?>) all.get(key)) {
            if (!(x instanceof String)) return fallback;
            out.add((String) x);
        }
        return out;
    }

    // ------------------------------------------------------------------ SharedPreferences

    @Override
    public Map<String, ?> getAll() {
        return all();
    }

    @Override
    public String getString(String key, String defValue) {
        return stringOf(all(), key, defValue);
    }

    @Override
    public Set<String> getStringSet(String key, Set<String> defValues) {
        final Set<String> v = stringSetOf(all(), key, null);
        return v == null ? defValues : v;
    }

    @Override
    public int getInt(String key, int defValue) {
        return intOf(all(), key, defValue);
    }

    @Override
    public long getLong(String key, long defValue) {
        return longOf(all(), key, defValue);
    }

    @Override
    public float getFloat(String key, float defValue) {
        return floatOf(all(), key, defValue);
    }

    @Override
    public boolean getBoolean(String key, boolean defValue) {
        return boolOf(all(), key, defValue);
    }

    @Override
    public boolean contains(String key) {
        return key != null && all().containsKey(key);
    }

    @Override
    public Editor edit() {
        return base.edit();
    }

    @Override
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        base.registerOnSharedPreferenceChangeListener(listener);
    }

    @Override
    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        base.unregisterOnSharedPreferenceChangeListener(listener);
    }
}
