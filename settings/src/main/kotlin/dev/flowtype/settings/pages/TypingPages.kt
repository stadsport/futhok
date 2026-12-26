package dev.flowtype.settings.pages

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.inputmethod.latin.settings.Settings
import dev.flowtype.settings.OldScreen
import dev.flowtype.settings.OldScreens
import dev.flowtype.settings.R
import dev.flowtype.settings.rememberBooleanPref
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardDivider
import dev.flowtype.settings.ui.FlowOutlinedButton
import dev.flowtype.settings.ui.NavCard
import dev.flowtype.settings.ui.SectionCard
import dev.flowtype.settings.ui.SettingsPage
import dev.flowtype.settings.ui.SwitchCard
import dev.flowtype.settings.ui.SwitchRow
import com.android.inputmethod.latin.R as ImeR

/** Correction, swiping, suggestions and learning (upstream's Preferences, Text correction and Gesture typing). */
@Composable
fun TypingPage(onBack: () -> Unit, onTune: () -> Unit, onVoice: () -> Unit) {
    val context = LocalContext.current
    var autoCap by rememberBooleanPref(Settings.PREF_AUTO_CAP, true)
    var doubleSpace by rememberBooleanPref(Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD, true)
    var autocorrect by rememberBooleanPref(Settings.PREF_AUTO_CORRECTION, true)
    var suggestions by rememberBooleanPref(Settings.PREF_SHOW_SUGGESTIONS, true)
    var adapt by rememberBooleanPref(dev.flowtype.ime.TapTargets.PREF, true)
    var nextWord by rememberBooleanPref(
        Settings.PREF_BIGRAM_PREDICTIONS,
        booleanResource(ImeR.bool.config_default_next_word_prediction),
    )
    var emoji by rememberBooleanPref(dev.flowtype.ime.EmojiSuggestion.PREF, true)
    var blockOffensive by rememberBooleanPref(
        Settings.PREF_BLOCK_POTENTIALLY_OFFENSIVE,
        booleanResource(ImeR.bool.config_block_potentially_offensive),
    )
    var clipboard by rememberBooleanPref(dev.flowtype.ime.ClipboardWatcher.PREF, false)
    var translator by rememberBooleanPref(dev.flowtype.ime.TranslatorBar.PREF, false)
    var learn by rememberBooleanPref(Settings.PREF_KEY_USE_PERSONALIZED_DICTS, true)
    var swipe by rememberBooleanPref(Settings.PREF_GESTURE_INPUT, true)
    var floating by rememberBooleanPref(Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT, true)
    var trail by rememberBooleanPref(Settings.PREF_GESTURE_PREVIEW_TRAIL, true)

    SettingsPage(stringResource(R.string.home_typing), onBack) {
        item {
            SectionCard(stringResource(R.string.typing_section_correction), listOf(
                {
                    SwitchRow(
                        stringResource(R.string.typing_autocorrect),
                        stringResource(R.string.typing_autocorrect_description),
                        autocorrect,
                        { autocorrect = it },
                    )
                },
                {
                    SwitchRow(
                        stringResource(R.string.typing_auto_cap),
                        stringResource(R.string.typing_auto_cap_description),
                        autoCap,
                        { autoCap = it },
                    )
                },
                {
                    SwitchRow(
                        stringResource(R.string.typing_double_space),
                        stringResource(R.string.typing_double_space_description),
                        doubleSpace,
                        { doubleSpace = it },
                    )
                },
                {
                    Column {
                        SwitchRow(
                            stringResource(R.string.typing_adapt),
                            stringResource(R.string.typing_adapt_description),
                            adapt,
                            {
                                adapt = it
                                if (!it) dev.flowtype.ime.TapTargets.forget(context)
                            },
                        )
                        if (adapt) {
                            Spacer(Modifier.height(6.dp))
                            FlowOutlinedButton(stringResource(R.string.typing_adapt_tune), onTune)
                        }
                    }
                },
            ))
        }
        item {
            SectionCard(stringResource(R.string.typing_section_swiping), listOf(
                {
                    SwitchRow(
                        stringResource(R.string.swipe_enabled),
                        stringResource(R.string.swipe_enabled_description),
                        swipe,
                        { swipe = it },
                    )
                },
                {
                    SwitchRow(
                        stringResource(R.string.swipe_floating_word),
                        stringResource(R.string.swipe_floating_word_description),
                        floating,
                        { floating = it },
                        enabled = swipe,
                    )
                },
                {
                    SwitchRow(
                        stringResource(R.string.swipe_trail),
                        stringResource(R.string.swipe_trail_description),
                        trail,
                        { trail = it },
                        enabled = swipe,
                    )
                },
            ))
        }
        item {
            SectionCard(stringResource(R.string.typing_section_suggestions), listOf(
                {
                    SwitchRow(
                        stringResource(R.string.typing_suggestions),
                        stringResource(R.string.typing_suggestions_description),
                        suggestions,
                        { suggestions = it },
                    )
                },
                {
                    SwitchRow(
                        stringResource(R.string.typing_next_word),
                        stringResource(R.string.typing_next_word_description),
                        nextWord,
                        { nextWord = it },
                        enabled = suggestions,
                    )
                },
                {
                    SwitchRow(
                        stringResource(R.string.typing_emoji),
                        stringResource(R.string.typing_emoji_description),
                        emoji,
                        { emoji = it },
                        enabled = suggestions,
                    )
                },
                {
                    SwitchRow(
                        stringResource(R.string.typing_learn),
                        stringResource(R.string.typing_learn_description),
                        learn,
                        { learn = it },
                    )
                },
                {
                    SwitchRow(
                        stringResource(R.string.typing_block_offensive),
                        stringResource(R.string.typing_block_offensive_description),
                        blockOffensive,
                        { blockOffensive = it },
                    )
                },
            ))
        }
        item {
            SwitchCard(
                stringResource(R.string.typing_clipboard),
                stringResource(R.string.typing_clipboard_description),
                clipboard,
                { clipboard = it },
            )
        }
        item {
            TranslatorCard(translator, { translator = it }, onVoice)
        }
        item {
            NavCard(
                stringResource(R.string.typing_personal_dictionary),
                stringResource(R.string.typing_personal_dictionary_description),
            ) { openPersonalDictionary(context) }
        }
    }
}

/** The translator's switch, whether this phone has what it needs, and what it doesn't do. */
@Composable
private fun TranslatorCard(on: Boolean, onChange: (Boolean) -> Unit, onVoice: () -> Unit) {
    val state = rememberVoiceStatus()?.translator
    SwitchCard(
        stringResource(R.string.typing_translator),
        stringResource(R.string.typing_translator_description),
        on,
        onChange,
        below = {
            CardDescription(stringResource(R.string.typing_translator_careful))
            if (state != null) {
                CardDivider()
                CardDescription(
                    stringResource(
                        when (state) {
                            VoiceStatus.Translator.READY -> R.string.typing_translator_ready
                            VoiceStatus.Translator.TESTING -> R.string.typing_translator_testing
                            VoiceStatus.Translator.BROKEN -> R.string.typing_translator_broken
                            VoiceStatus.Translator.MISSING -> R.string.typing_translator_missing
                            VoiceStatus.Translator.NO_MEMORY -> R.string.typing_translator_memory
                        },
                    ),
                )
                if (state == VoiceStatus.Translator.MISSING) {
                    Spacer(Modifier.height(12.dp))
                    FlowOutlinedButton(stringResource(R.string.voice_setup_open), onVoice)
                }
            }
        },
    ) {
        listOf(
            R.string.typing_translator_limit_fields,
            R.string.typing_translator_limit_typing,
            R.string.typing_translator_limit_chinese,
            R.string.typing_translator_limit_speakers,
        ).forEachIndexed { i, limit ->
            if (i > 0) Spacer(Modifier.height(8.dp))
            CardDescription(stringResource(limit))
        }
    }
}

/** The system's personal dictionary screen, or upstream's own where the phone has none. */
private fun openPersonalDictionary(context: Context) {
    val system = Intent("android.settings.USER_DICTIONARY_SETTINGS")
    if (context.packageManager.resolveActivity(system, PackageManager.MATCH_DEFAULT_ONLY) != null) {
        context.startActivity(system)
    } else {
        OldScreens.open(context, OldScreen.PERSONAL_DICTIONARY)
    }
}
