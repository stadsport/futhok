package dev.flowtype.settings.pages

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.inputmethod.latin.settings.Settings
import dev.flowtype.ime.LearnedWords
import dev.flowtype.ime.VocabularyList
import dev.flowtype.settings.R
import dev.flowtype.settings.rememberBooleanPref
import dev.flowtype.settings.rememberStringPref
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowOutlinedButton
import dev.flowtype.settings.ui.FlowText
import dev.flowtype.settings.ui.LocalFlowPalette
import dev.flowtype.settings.ui.SettingsCard

private enum class Ask { EXPORT, IMPORT, WIPE }

/**
 * Learned words: how much there is, and export, import and delete (task 7). Exports are a plain
 * zip, so the export warns first; import and delete replace what's there, so they ask first.
 */
@Composable
fun LearnedWordsCard() {
    val context = LocalContext.current
    val learn by rememberBooleanPref(Settings.PREF_KEY_USE_PERSONALIZED_DICTS, true)
    var bytes by remember { mutableStateOf<Long?>(null) }
    var changes by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var busy by remember { mutableStateOf(false) }
    val vocabulary by rememberStringPref(VocabularyList.PREF, "")
    LaunchedEffect(changes) { LearnedWords.size(context) { bytes = it } }

    val strings = context.resources
    fun finish(ok: String): LearnedWords.Done = LearnedWords.Done { result, _ ->
        busy = false
        changes++
        status = when (result) {
            LearnedWords.Result.OK -> ok
            LearnedWords.Result.NOT_AN_EXPORT -> strings.getString(R.string.learned_not_an_export)
            else -> strings.getString(R.string.learned_failed)
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val out = uri?.let { context.contentResolver.openOutputStream(it) } ?: return@rememberLauncherForActivityResult
        busy = true
        LearnedWords.export(context, out, finish(strings.getString(R.string.learned_exported)))
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val input = uri?.let { context.contentResolver.openInputStream(it) } ?: return@rememberLauncherForActivityResult
        busy = true
        LearnedWords.importFrom(context, input, finish(strings.getString(R.string.learned_imported)))
    }

    SettingsCard {
        CardTitle(stringResource(R.string.learned_title))
        Spacer(Modifier.height(6.dp))
        val size = bytes
        CardDescription(
            when {
                size == null -> stringResource(R.string.learned_counting)
                size == 0L -> stringResource(R.string.learned_none)
                else -> stringResource(R.string.learned_size, Formatter.formatShortFileSize(context, size))
            },
        )
        if (!learn) {
            Spacer(Modifier.height(6.dp))
            CardDescription(stringResource(R.string.learned_off))
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowOutlinedButton(stringResource(R.string.learned_export), { ask = Ask.EXPORT }, enabled = !busy && ((size ?: 0) > 0 || vocabulary.isNotEmpty()))
            FlowOutlinedButton(stringResource(R.string.learned_import), { ask = Ask.IMPORT }, enabled = !busy && learn)
            FlowOutlinedButton(stringResource(R.string.learned_wipe), { ask = Ask.WIPE }, enabled = !busy && (size ?: 0) > 0)
        }
        status?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = FlowText.cardMeta, color = LocalFlowPalette.current.cardMeta)
        }
    }

    val asking = ask ?: return
    val (title, body, confirm) = when (asking) {
        Ask.EXPORT -> Triple(R.string.learned_export_title, R.string.learned_export_warning, R.string.learned_export_confirm)
        Ask.IMPORT -> Triple(R.string.learned_import_title, R.string.learned_import_warning, R.string.learned_import_confirm)
        Ask.WIPE -> Triple(R.string.learned_wipe_title, R.string.learned_wipe_warning, R.string.learned_wipe_confirm)
    }
    AlertDialog(
        onDismissRequest = { ask = null },
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body), style = FlowText.cardBody) },
        confirmButton = {
            TextButton({
                ask = null
                status = null
                when (asking) {
                    Ask.EXPORT -> export.launch("futhok-learned-words.zip")
                    Ask.IMPORT -> import.launch(arrayOf("application/zip", "application/octet-stream"))
                    Ask.WIPE -> {
                        busy = true
                        LearnedWords.wipe(context, finish(strings.getString(R.string.learned_wiped)))
                    }
                }
            }) { Text(stringResource(confirm)) }
        },
        dismissButton = { TextButton({ ask = null }) { Text(stringResource(R.string.learned_cancel)) } },
    )
}
