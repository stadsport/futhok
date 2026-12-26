package dev.flowtype.settings.pages

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.flowtype.settings.R
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowSpacing
import dev.flowtype.settings.ui.FlowText
import dev.flowtype.settings.ui.LocalFlowPalette
import dev.flowtype.settings.ui.NavCard
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything open source in the app; each opens its licence. */
@Composable
fun LicencesPage(onBack: () -> Unit, onOpen: (Int) -> Unit) {
    SettingsPage(stringResource(R.string.home_licences), onBack) {
        item { SettingsCard { CardDescription(stringResource(R.string.licences_intro)) } }
        LICENCES.forEachIndexed { i, licence ->
            item { NavCard(licence.name, "${licence.licence}. ${licence.use}.") { onOpen(i) } }
        }
    }
}

/** One licence: what it covers, its notice and its full text. */
@Composable
fun LicenceTextPage(index: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val p = LocalFlowPalette.current
    val licence = LICENCES[index]
    // Read off the main thread: LiteRT's notices are 2 MB.
    val paragraphs by produceState(emptyList<String>(), index) {
        value = withContext(Dispatchers.IO) { paragraphs(licence.text ?: readAsset(context, licence.asset!!)) }
    }
    SettingsPage(licence.name, onBack) {
        item {
            SettingsCard {
                CardTitle(licence.licence)
                Spacer(Modifier.height(8.dp))
                Text(licence.notice, style = FlowText.cardBody, color = p.bodyText)
            }
        }
        items(paragraphs) { paragraph ->
            Text(
                paragraph,
                modifier = Modifier.padding(horizontal = FlowSpacing.CARD_PADDING.dp),
                style = FlowText.cardBody,
                color = p.cardDescription,
            )
        }
    }
}

/**
 * Licence files are hard-wrapped for 80 columns: this rejoins each paragraph so it fits the
 * screen. One list item per paragraph keeps scrolling light.
 */
private fun paragraphs(body: String): List<String> =
    body.trim().split(Regex("\n\\s*\n")).map { it.lines().joinToString(" ", transform = String::trim) }

private fun readAsset(context: Context, path: String): String =
    context.assets.open(path).bufferedReader().use { it.readText() }
