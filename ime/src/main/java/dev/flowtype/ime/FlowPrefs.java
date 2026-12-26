package dev.flowtype.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.UserManager;
import android.preference.PreferenceManager;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * The keyboard's settings, safe before the first unlock after a restart (Direct Boot).
 *
 * <p>Settings live in credential-encrypted storage, which Android keeps locked until the user
 * first unlocks. Until then the keyboard reads {@link #LOCKED}: every setting at its default,
 * and writes go nowhere, so nothing (least of all anything learned) lands in device-encrypted
 * storage. At unlock the keyboard switches to the real settings (LatinIME's unlock receiver).
 */
public final class FlowPrefs {
    private FlowPrefs() {}

    /** True once the user has unlocked since boot, so credential-encrypted storage is readable. */
    public static boolean isUnlocked(Context context) {
        UserManager users = context.getSystemService(UserManager.class);
        return users == null || users.isUserUnlocked();
    }

    /** The user's settings, or {@link #LOCKED} before the first unlock. */
    @SuppressWarnings("deprecation") // LatinIME's settings use android.preference throughout.
    public static SharedPreferences get(Context context) {
        return isUnlocked(context) ? PreferenceManager.getDefaultSharedPreferences(context) : LOCKED;
    }

    /** Settings before the first unlock: all defaults, writes discarded. */
    public static final SharedPreferences LOCKED = new SharedPreferences() {
        @Override public Map<String, ?> getAll() { return Collections.emptyMap(); }
        @Override public String getString(String key, String defValue) { return defValue; }
        @Override public Set<String> getStringSet(String key, Set<String> defValues) { return defValues; }
        @Override public int getInt(String key, int defValue) { return defValue; }
        @Override public long getLong(String key, long defValue) { return defValue; }
        @Override public float getFloat(String key, float defValue) { return defValue; }
        @Override public boolean getBoolean(String key, boolean defValue) { return defValue; }
        @Override public boolean contains(String key) { return false; }
        @Override public Editor edit() { return DISCARD; }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    };

    private static final SharedPreferences.Editor DISCARD = new SharedPreferences.Editor() {
        @Override public SharedPreferences.Editor putString(String key, String value) { return this; }
        @Override public SharedPreferences.Editor putStringSet(String key, Set<String> values) { return this; }
        @Override public SharedPreferences.Editor putInt(String key, int value) { return this; }
        @Override public SharedPreferences.Editor putLong(String key, long value) { return this; }
        @Override public SharedPreferences.Editor putFloat(String key, float value) { return this; }
        @Override public SharedPreferences.Editor putBoolean(String key, boolean value) { return this; }
        @Override public SharedPreferences.Editor remove(String key) { return this; }
        @Override public SharedPreferences.Editor clear() { return this; }
        @Override public boolean commit() { return true; }
        @Override public void apply() {}
    };
}
