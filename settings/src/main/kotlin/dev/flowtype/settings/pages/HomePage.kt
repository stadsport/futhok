package dev.flowtype.settings.pages

import android.content.Context
import android.content.pm.ApplicationInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.android.inputmethod.latin.utils.UncachedInputMethodManagerUtils
import dev.flowtype.settings.Findable
import dev.flowtype.settings.OldScreen
import dev.flowtype.settings.OldScreens
import dev.flowtype.settings.Page
import dev.flowtype.settings.Place
import dev.flowtype.settings.R
import dev.flowtype.settings.SettingsSearch
import dev.flowtype.settings.rememberBooleanPref
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowButton
import dev.flowtype.settings.ui.FlowText
import dev.flowtype.settings.ui.HintCard
import dev.flowtype.settings.ui.LocalFlowPalette
import dev.flowtype.settings.ui.NavCard
import dev.flowtype.settings.ui.SearchField
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage

/** Whether the user has put away the suggestion to download the voice models. */
internal const val PREF_VOICE_DISMISSED = "flow_voice_setup_dismissed"

/** Whether FlowType is turned on in the system's keyboard list, and whether it is the one in use. */
enum class SetupState { NOT_ENABLED, NOT_CURRENT, READY }

fun setupState(context: Context): SetupState {
    val imm = context.getSystemService(InputMethodManager::class.java)
    return when {
        !UncachedInputMethodManagerUtils.isThisImeEnabled(context, imm) -> SetupState.NOT_ENABLED
        !UncachedInputMethodManagerUtils.isThisImeCurrent(context, imm) -> SetupState.NOT_CURRENT
        else -> SetupState.READY
    }
}

@OptIn(ExperimentalLayoutApi::class) // isImeVisible
@Composable
fun HomePage(resumes: Int, onOpen: (Page) -> Unit, onFind: (Page, title: String) -> Unit) {
    val context = LocalContext.current
    // Re-read on every resume and focus change: the user may have just turned FlowType on.
    val setup = remember(resumes) { setupState(context) }
    val version = remember { versionLine(context) }
    val debuggable = remember { context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    var voiceDismissed by rememberBooleanPref(PREF_VOICE_DISMISSED, false)
    val voice = if (setup == SetupState.READY && !voiceDismissed) rememberVoiceStatus() else null
    var query by rememberSaveable { mutableStateOf("") }
    val resources = LocalResources.current
    val found = remember(query, resources) { SettingsSearch.find(query) { resources.getString(it) } }
    // Back closes the keyboard first, then clears the search.
    BackHandler(enabled = query.isNotEmpty() && !WindowInsets.isImeVisible) { query = "" }
    SettingsPage(stringResource(R.string.settings_title), onBack = null, aboveKeyboard = true) {
        item(key = "search") { SearchField(query, onQuery = { query = it }) }
        if (query.isNotBlank()) {
            results(found, onLanguages = { OldScreens.openLanguages(context) }, onFind)
            return@SettingsPage
        }
        if (setup != SetupState.READY) {
            item { SetupCard(setup, onOpen = { onOpen(Page.SETUP) }) }
        } else if (!voiceDismissed && voice?.suggest == true) {
            item { VoiceSetupCard(voice, onOpen = { onOpen(Page.VOICE) }, onDismiss = { voiceDismissed = true }) }
        }
        val pages = listOf(
            Triple(R.string.home_appearance, R.string.home_appearance_description, Page.APPEARANCE),
            Triple(R.string.home_typing, R.string.home_typing_description, Page.TYPING),
            Triple(R.string.home_sound, R.string.home_sound_description, Page.SOUND),
            Triple(R.string.voice_title, R.string.home_voice_description, Page.VOICE),
        )
        pages.forEach { (title, description, page) ->
            item { NavCard(stringResource(title), stringResource(description)) { onOpen(page) } }
        }
        item {
            NavCard(
                stringResource(R.string.home_languages),
                stringResource(R.string.home_languages_description),
            ) { OldScreens.openLanguages(context) }
        }
        item {
            NavCard(
                stringResource(R.string.home_privacy),
                stringResource(R.string.home_privacy_description),
            ) { onOpen(Page.PRIVACY) }
        }
        item {
            NavCard(
                stringResource(R.string.home_licences),
                stringResource(R.string.home_licences_description),
            ) { onOpen(Page.LICENCES) }
        }
        item {
            NavCard(
                stringResource(R.string.home_report),
                stringResource(R.string.home_report_description),
            ) { onOpen(Page.REPORT) }
        }
        if (debuggable) {
            item {
                NavCard(
                    stringResource(R.string.advanced_debug),
                    stringResource(R.string.advanced_debug_description),
                ) { OldScreens.open(context, OldScreen.DEBUG) }
            }
        }
        item {
            Text(
                version,
                Modifier.fillMaxWidth().padding(top = 4.dp),
                style = FlowText.cardMeta,
                color = LocalFlowPalette.current.cardDescription,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** What the search found: settings to open, and how to do what is done on the keyboard. */
private fun LazyListScope.results(found: List<Findable>, onLanguages: () -> Unit, onFind: (Page, title: String) -> Unit) {
    item(key = "found") {
        Text(
            if (found.isEmpty()) stringResource(R.string.search_none)
            else pluralStringResource(R.plurals.search_found, found.size, found.size),
            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            style = FlowText.cardBody,
            color = LocalFlowPalette.current.cardDescription,
        )
    }
    items(found, key = { it.title }) { entry ->
        val title = stringResource(entry.title)
        when (val place = entry.place) {
            is Place.Keyboard -> HintCard(stringResource(R.string.search_on_keyboard), title, stringResource(place.how))
            is Place.Languages -> NavCard(title, stringResource(R.string.home_languages_description), onLanguages)
            is Place.On -> {
                val (page, description) = pageTexts(place.page)
                // A page itself shows what is on it, and a setting where it is.
                NavCard(title, stringResource(if (page == entry.title) description else page)) { onFind(place.page, title) }
            }
        }
    }
}

/** A page's title and description. */
private fun pageTexts(page: Page): Pair<Int, Int> = when (page) {
    Page.APPEARANCE -> R.string.home_appearance to R.string.home_appearance_description
    Page.TYPING -> R.string.home_typing to R.string.home_typing_description
    Page.TUNE -> R.string.home_typing to R.string.home_typing_description
    Page.SOUND -> R.string.home_sound to R.string.home_sound_description
    Page.VOICE, Page.VOCABULARY -> R.string.voice_title to R.string.home_voice_description
    Page.PRIVACY -> R.string.home_privacy to R.string.home_privacy_description
    Page.LICENCES -> R.string.home_licences to R.string.home_licences_description
    Page.REPORT -> R.string.home_report to R.string.home_report_description
    Page.HOME, Page.SETUP, Page.LICENCE_TEXT -> error("the search doesn't lead to $page")
}

@Composable
private fun SetupCard(setup: SetupState, onOpen: () -> Unit) {
    val enable = setup == SetupState.NOT_ENABLED
    SettingsCard {
        CardTitle(stringResource(if (enable) R.string.setup_enable_title else R.string.setup_switch_title))
        Spacer(Modifier.height(8.dp))
        CardDescription(
            stringResource(if (enable) R.string.setup_enable_description else R.string.setup_switch_description),
        )
        Spacer(Modifier.height(16.dp))
        FlowButton(stringResource(R.string.setup_continue), onOpen)
    }
}

/** "Futhok 0.0.1 (full)": the version, and foss for the F-Droid build. */
internal fun versionLine(context: Context): String {
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    val flavor = if (context.packageName.endsWith(".foss")) "foss" else "full"
    return context.getString(R.string.home_version, version, flavor)
}
