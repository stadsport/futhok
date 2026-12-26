package dev.flowtype.settings.pages

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.flowtype.ime.VocabularyList
import dev.flowtype.settings.R
import dev.flowtype.settings.rememberStringPref
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowButton
import dev.flowtype.settings.ui.FlowText
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage

/** The names and terms dictation should spell right (docs/phases/phase-4.md, task 7). */
@Composable
fun VocabularyPage(onBack: () -> Unit) {
    var stored by rememberStringPref(VocabularyList.PREF, "")
    val entries = remember(stored) { VocabularyList.parse(stored) }
    // The term being changed, "" for a new one, null for none.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val full = entries.size >= VocabularyList.MAX

    SettingsPage(stringResource(R.string.vocabulary_title), onBack) {
        item {
            SettingsCard {
                CardDescription(stringResource(R.string.vocabulary_about))
                Spacer(Modifier.height(16.dp))
                FlowButton(stringResource(R.string.vocabulary_add), { editing = "" }, enabled = !full)
                if (full) {
                    Spacer(Modifier.height(10.dp))
                    CardDescription(stringResource(R.string.vocabulary_full, VocabularyList.MAX))
                }
            }
        }
        items(entries.size, key = { entries[it].term.lowercase() }) { i ->
            val entry = entries[i]
            SettingsCard(onClick = { editing = entry.term }, onClickLabel = stringResource(R.string.vocabulary_change)) {
                CardTitle(entry.term)
                if (entry.sounds.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    CardDescription(stringResource(R.string.vocabulary_sounds_like, entry.sounds))
                }
            }
        }
    }

    val old = editing ?: return
    val before = entries.firstOrNull { it.term == old }
    var term by rememberSaveable(old) { mutableStateOf(old) }
    var sounds by rememberSaveable(old) { mutableStateOf(before?.sounds.orEmpty()) }
    fun save(changed: List<VocabularyList.Entry>) {
        stored = VocabularyList.format(changed)
        editing = null
    }
    AlertDialog(
        onDismissRequest = { editing = null },
        title = { Text(stringResource(if (before == null) R.string.vocabulary_add else R.string.vocabulary_change)) },
        text = {
            Column {
                OutlinedTextField(
                    value = term,
                    onValueChange = { term = it.take(VocabularyList.MAX_LENGTH) },
                    label = { Text(stringResource(R.string.vocabulary_term)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = sounds,
                    onValueChange = { sounds = it.take(VocabularyList.MAX_LENGTH) },
                    label = { Text(stringResource(R.string.vocabulary_sounds)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.vocabulary_sounds_help), style = FlowText.cardBody)
                if (before != null) {
                    TextButton({ save(VocabularyList.without(entries, before)) }) { Text(stringResource(R.string.vocabulary_remove)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                {
                    val changed = VocabularyList.Entry(term, sounds)
                    // A renamed term keeps its place.
                    save(
                        if (before == null) VocabularyList.with(entries, changed)
                        else VocabularyList.with(
                            entries.filter { it == before || !it.term.equals(changed.term, ignoreCase = true) }.map { if (it == before) changed else it },
                            changed,
                        ),
                    )
                },
                enabled = term.isNotBlank(),
            ) { Text(stringResource(R.string.vocabulary_save)) }
        },
        dismissButton = { TextButton({ editing = null }) { Text(stringResource(R.string.learned_cancel)) } },
    )
}
