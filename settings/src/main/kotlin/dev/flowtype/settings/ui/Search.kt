package dev.flowtype.settings.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.flowtype.settings.R
import kotlinx.coroutines.delay

/** The setting the search leads to, by its title: its page scrolls there and marks it for a moment. */
class SearchTarget(val title: String) {
    /** The page has got to it, or doesn't have it on this phone. */
    var reached by mutableStateOf(false)
    internal var marked = false
}

val LocalSearchTarget = compositionLocalOf<SearchTarget?> { null }

/** Goes through the page until the target turns up: rows further down aren't there before. */
internal suspend fun LazyListState.scrollTo(target: SearchTarget) {
    withFrameNanos {}
    for (i in 0 until layoutInfo.totalItemsCount) {
        scrollToItem(i)
        repeat(2) { withFrameNanos {} }
        if (target.reached) return
    }
    scrollToItem(0)
    target.reached = true
}

/** On a setting's title: what [LocalSearchTarget] is looking for. */
@Composable
internal fun Modifier.searchTarget(title: String): Modifier {
    val target = LocalSearchTarget.current
    if (target == null || target.title != title) return this
    val accent = LocalFlowPalette.current.accent
    val below = with(LocalDensity.current) { 260.dp.toPx() }
    val view = remember(target) { BringIntoViewRequester() }
    val glow = remember(target) { Animatable(if (target.marked) 0f else 1f) }
    LaunchedEffect(target) {
        if (target.marked) return@LaunchedEffect
        target.reached = true
        withFrameNanos {}
        view.bringIntoView(Rect(0f, 0f, 1f, below)) // with its description and control
        delay(1_000)
        glow.animateTo(0f, tween(900))
        target.marked = true
    }
    return bringIntoViewRequester(view).drawBehind {
        val x = 6.dp.toPx()
        val y = 2.dp.toPx()
        drawRoundRect(
            accent.copy(alpha = 0.4f * glow.value),
            Offset(-x, -y),
            Size(size.width + 2 * x, size.height + 2 * y),
            CornerRadius(6.dp.toPx()),
        )
    }
}

/** The search box above the settings pages. */
@Composable
fun SearchField(query: String, onQuery: (String) -> Unit) {
    val p = LocalFlowPalette.current
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = { Icon(FlowIcons.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton({ onQuery("") }) {
                    Icon(FlowIcons.Clear, contentDescription = stringResource(R.string.search_clear))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The results are there already: this only makes room for them.
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = p.card,
            unfocusedContainerColor = p.card,
            focusedBorderColor = p.accent,
            unfocusedBorderColor = p.cardBorder,
            cursorColor = p.accent,
            focusedPlaceholderColor = p.cardDescription,
            unfocusedPlaceholderColor = p.cardDescription,
            focusedLeadingIconColor = p.cardMeta,
            unfocusedLeadingIconColor = p.cardMeta,
            focusedTrailingIconColor = p.cardMeta,
            unfocusedTrailingIconColor = p.cardMeta,
        ),
    )
}

/** Something that is done on the keyboard, and how: a card that opens nothing. */
@Composable
fun HintCard(meta: String, title: String, how: String) {
    SettingsCard {
        Text(meta, style = FlowText.cardMeta, color = LocalFlowPalette.current.accent)
        Spacer(Modifier.height(4.dp))
        CardTitle(title)
        Spacer(Modifier.height(8.dp))
        CardDescription(how)
    }
}
