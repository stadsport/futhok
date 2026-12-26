package dev.flowtype.ime;

import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Preferences held in memory, for tests. */
final class FakePrefs implements SharedPreferences {
    private final Map<String, Object> mValues = new HashMap<>();

    @Override public Map<String, ?> getAll() { return mValues; }
    @Override public String getString(String key, String def) { return mValues.containsKey(key) ? (String) mValues.get(key) : def; }
    @SuppressWarnings("unchecked")
    @Override public Set<String> getStringSet(String key, Set<String> def) { return mValues.containsKey(key) ? (Set<String>) mValues.get(key) : def; }
    @Override public int getInt(String key, int def) { return mValues.containsKey(key) ? (Integer) mValues.get(key) : def; }
    @Override public long getLong(String key, long def) { return mValues.containsKey(key) ? (Long) mValues.get(key) : def; }
    @Override public float getFloat(String key, float def) { return mValues.containsKey(key) ? (Float) mValues.get(key) : def; }
    @Override public boolean getBoolean(String key, boolean def) { return mValues.containsKey(key) ? (Boolean) mValues.get(key) : def; }
    @Override public boolean contains(String key) { return mValues.containsKey(key); }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

    @Override public Editor edit() {
        return new Editor() {
            @Override public Editor putString(String k, String v) { mValues.put(k, v); return this; }
            @Override public Editor putStringSet(String k, Set<String> v) { mValues.put(k, v); return this; }
            @Override public Editor putInt(String k, int v) { mValues.put(k, v); return this; }
            @Override public Editor putLong(String k, long v) { mValues.put(k, v); return this; }
            @Override public Editor putFloat(String k, float v) { mValues.put(k, v); return this; }
            @Override public Editor putBoolean(String k, boolean v) { mValues.put(k, v); return this; }
            @Override public Editor remove(String k) { mValues.remove(k); return this; }
            @Override public Editor clear() { mValues.clear(); return this; }
            @Override public boolean commit() { return true; }
            @Override public void apply() {}
        };
    }
}
