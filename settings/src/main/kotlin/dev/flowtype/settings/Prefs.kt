package dev.flowtype.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * The keyboard's own preferences file. The keyboard listens for changes to it, so a setting
 * changed here applies to the keyboard straight away.
 */
@Suppress("DEPRECATION") // The keyboard reads android.preference's default file; so must we.
fun keyboardPrefs(context: Context): SharedPreferences =
    android.preference.PreferenceManager.getDefaultSharedPreferences(context)

/** Holds a stored value; setting it writes it to the preferences file. */
private class PrefState<T>(
    private val prefs: SharedPreferences,
    private val write: SharedPreferences.Editor.(T) -> Unit,
    initial: T,
) : MutableState<T> {
    /** The stored value, updated without writing when it changes elsewhere. */
    val stored = mutableStateOf(initial)

    override var value: T
        get() = stored.value
        set(v) {
            stored.value = v
            prefs.edit().apply { write(v) }.apply()
        }

    override fun component1(): T = value
    override fun component2(): (T) -> Unit = { value = it }
}

/**
 * A preference as Compose state: reading it follows the stored value, including changes made
 * elsewhere (the keyboard, another screen); setting it stores the new value.
 */
@Composable
private fun <T> rememberPref(
    key: String,
    read: (SharedPreferences) -> T,
    write: SharedPreferences.Editor.(T) -> Unit,
): MutableState<T> {
    val prefs = keyboardPrefs(LocalContext.current)
    val state = remember(key) { PrefState(prefs, write, read(prefs)) }
    DisposableEffect(key) {
        // SharedPreferences keeps listeners weakly, so this reference must live here.
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, changed ->
            if (changed == key || changed == null) state.stored.value = read(p)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

@Composable
fun rememberBooleanPref(key: String, default: Boolean): MutableState<Boolean> =
    rememberPref(key, { it.getBoolean(key, default) }, { putBoolean(key, it) })

@Composable
fun rememberStringPref(key: String, default: String): MutableState<String> =
    rememberPref(key, { it.getString(key, default) ?: default }, { putString(key, it) })

@Composable
fun rememberIntPref(key: String, default: Int): MutableState<Int> =
    rememberPref(key, { it.getInt(key, default) }, { putInt(key, it) })

@Composable
fun rememberFloatPref(key: String, default: Float): MutableState<Float> =
    rememberPref(key, { it.getFloat(key, default) }, { putFloat(key, it) })
