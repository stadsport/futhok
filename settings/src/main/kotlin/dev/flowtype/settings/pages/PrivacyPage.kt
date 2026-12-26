package dev.flowtype.settings.pages

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.flowtype.settings.R
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowOutlinedButton
import dev.flowtype.settings.ui.ReadingCard
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage

/**
 * How FlowType treats your data, in plain words. Only what this build does: each claim is checked
 * by `AboutPagesTest` or a build check (docs/GUARDRAILS.md).
 */
@Composable
fun PrivacyPage(onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.home_privacy), onBack) {
        item { LearnedWordsCard() }
        val sections = listOf(
            R.string.privacy_offline_title to listOf(R.string.privacy_offline_1, R.string.privacy_offline_3, R.string.privacy_offline_2),
            R.string.privacy_typing_title to listOf(R.string.privacy_typing_1, R.string.privacy_typing_2, R.string.privacy_typing_3, R.string.privacy_typing_4),
            R.string.privacy_voice_title to listOf(R.string.privacy_voice_1, R.string.privacy_voice_2, R.string.privacy_voice_3, R.string.privacy_voice_4,
                R.string.privacy_voice_5, R.string.privacy_voice_6, R.string.privacy_voice_7),
            R.string.privacy_clipboard_title to listOf(R.string.privacy_clipboard_1, R.string.privacy_clipboard_2),
            R.string.privacy_translator_title to listOf(R.string.privacy_translator_1, R.string.privacy_translator_2),
            R.string.privacy_backup_title to listOf(R.string.privacy_backup_1),
            R.string.privacy_dictionary_title to listOf(R.string.privacy_dictionary_1),
        )
        sections.forEach { (title, paragraphs) ->
            item { ReadingCard(stringResource(title), paragraphs.map { stringResource(it) }) }
        }
        item { PolicyCard() }
    }
}

/** Who to ask, and the same policy as a public page, which Google Play wants linked. A browser opens it; Futhok sends nothing. */
@Composable
private fun PolicyCard() {
    val context = LocalContext.current
    val address = stringResource(R.string.privacy_policy_url)
    var failed by rememberSaveable { mutableStateOf(false) }
    SettingsCard {
        CardTitle(stringResource(R.string.privacy_policy_title))
        Spacer(Modifier.height(8.dp))
        CardDescription(stringResource(R.string.privacy_policy_1, stringResource(R.string.privacy_contact)))
        Spacer(Modifier.height(8.dp))
        CardDescription(stringResource(R.string.privacy_policy_2))
        Spacer(Modifier.height(16.dp))
        FlowOutlinedButton(stringResource(R.string.privacy_policy_open), {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
            } catch (e: ActivityNotFoundException) {
                failed = true
            }
        })
        if (failed) {
            Spacer(Modifier.height(12.dp))
            CardDescription(stringResource(R.string.report_no_browser, address))
        }
    }
}
