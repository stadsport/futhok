package dev.flowtype.settings

import android.content.Context
import android.content.Intent
import android.preference.PreferenceActivity
import android.view.inputmethod.InputMethodManager
import com.android.inputmethod.latin.settings.CustomInputStyleSettingsFragment
import com.android.inputmethod.latin.settings.DebugSettingsFragment
import com.android.inputmethod.latin.userdictionary.UserDictionaryList
import com.android.inputmethod.latin.settings.SettingsActivity
import com.android.inputmethod.latin.utils.IntentUtils

/**
 * Upstream LatinIME's settings screens that FlowType's pages have not replaced yet. Each opens on
 * its own, with a back arrow that returns here.
 */
enum class OldScreen(val fragment: String) {
    CUSTOM_INPUT_STYLES(CustomInputStyleSettingsFragment::class.java.name),
    PERSONAL_DICTIONARY(UserDictionaryList::class.java.name),
    DEBUG(DebugSettingsFragment::class.java.name),
}

object OldScreens {
    fun intent(context: Context, screen: OldScreen): Intent =
        Intent(context, SettingsActivity::class.java)
            .putExtra(PreferenceActivity.EXTRA_SHOW_FRAGMENT, screen.fragment)
            .putExtra(SettingsActivity.EXTRA_SHOW_HOME_AS_UP, true)

    fun open(context: Context, screen: OldScreen) = context.startActivity(intent(context, screen))

    /** FlowType's id in the system's keyboard list, or null if the system doesn't list it. */
    fun inputMethodId(context: Context): String? =
        context.getSystemService(InputMethodManager::class.java).inputMethodList
            .firstOrNull { it.packageName == context.packageName }?.id

    /** The system's language picker for FlowType. */
    fun openLanguages(context: Context) {
        context.startActivity(
            IntentUtils.getInputLanguageSelectionIntent(
                inputMethodId(context),
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            ),
        )
    }
}
