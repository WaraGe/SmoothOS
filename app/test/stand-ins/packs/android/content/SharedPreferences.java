package android.content;

import java.util.Map;
import java.util.Set;

/** v0.3.6: the members of Android's SharedPreferences that Packs (and its Link.prefs) uses, for the JVM FakeFs test.
 * v0.4.7: completed with getFloat and the two change listeners so the real SafePrefs wrapper compiles on the PC. */
public interface SharedPreferences {
    Map<String, ?> getAll();

    String getString(String key, String defValue);

    int getInt(String key, int defValue);

    long getLong(String key, long defValue);

    float getFloat(String key, float defValue);

    boolean getBoolean(String key, boolean defValue);

    Set<String> getStringSet(String key, Set<String> defValues);

    boolean contains(String key);

    Editor edit();

    void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);

    void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);

    interface OnSharedPreferenceChangeListener {
        void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key);
    }

    interface Editor {
        Editor putString(String key, String value);

        Editor putInt(String key, int value);

        Editor putLong(String key, long value);

        Editor putBoolean(String key, boolean value);

        Editor putStringSet(String key, Set<String> values);

        Editor remove(String key);

        Editor clear();

        void apply();

        boolean commit();
    }
}
