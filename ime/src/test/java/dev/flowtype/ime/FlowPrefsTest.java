package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;

public class FlowPrefsTest {
    @Test
    public void lockedSettingsAreDefaultsAndKeepNothing() {
        SharedPreferences locked = FlowPrefs.LOCKED;
        assertTrue(locked.edit().putBoolean("pref_key_use_personalized_dicts", false)
                .putString("flow_theme_mode", "black").commit());
        assertTrue(locked.getBoolean("pref_key_use_personalized_dicts", true));
        assertEquals("system", locked.getString("flow_theme_mode", "system"));
        assertEquals(7, locked.getInt("x", 7));
        assertFalse(locked.contains("flow_theme_mode"));
        assertTrue(locked.getAll().isEmpty());
    }
}
