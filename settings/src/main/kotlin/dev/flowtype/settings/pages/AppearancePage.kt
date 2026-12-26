package dev.flowtype.settings.pages

import android.content.Context
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.inputmethod.latin.settings.Settings
import dev.flowtype.ime.KeyboardPlacement
import dev.flowtype.ime.NumberRow
import dev.flowtype.ime.KeyboardStyle
import dev.flowtype.settings.R
import dev.flowtype.settings.rememberBooleanPref
import dev.flowtype.settings.rememberStringPref
import dev.flowtype.settings.ui.ButtonGroup
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowIcons
import dev.flowtype.settings.ui.FlowOutlinedButton
import dev.flowtype.settings.ui.FlowSpacing
import dev.flowtype.settings.ui.FlowText
import dev.flowtype.settings.ui.LocalFlowPalette
import dev.flowtype.settings.ui.NavCard
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage
import dev.flowtype.settings.ui.StepperSlider
import dev.flowtype.settings.ui.SwitchCard
import dev.flowtype.settings.OldScreen
import dev.flowtype.settings.OldScreens
import com.android.inputmethod.latin.R as ImeR

private const val ACCENT_MS = 250

/** The keyboard's look and layout: light or dark, theme, accent, font, label size, split keyboard, size and position. */
@Composable
fun AppearancePage(resumes: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    var mode by rememberStringPref(KeyboardStyle.PREF_MODE, KeyboardStyle.DEFAULT_MODE)
    var theme by rememberStringPref(KeyboardStyle.PREF_THEME, KeyboardStyle.THEME_CLASSIC)
    var accent by rememberStringPref(KeyboardStyle.PREF_ACCENT, KeyboardStyle.DEFAULT_ACCENT)
    var font by rememberStringPref(KeyboardStyle.PREF_FONT, KeyboardStyle.FONT_DEFAULT)
    var labelSize by rememberStringPref(KeyboardStyle.PREF_LABEL_SIZE, KeyboardStyle.DEFAULT_LABEL_PERCENT.toString())
    var split by rememberBooleanPref(
        Settings.PREF_ENABLE_SPLIT_KEYBOARD,
        booleanResource(ImeR.bool.flow_default_split_keyboard),
    )
    val percent = remember(labelSize) { KeyboardStyle.labelPercent(context) }
    val surface = KeyboardStyle.surface(mode, isSystemInDarkTheme())
    val percentFormat = stringResource(R.string.appearance_label_size_value)

    SettingsPage(stringResource(R.string.home_appearance), onBack) {
        item {
            SettingsCard {
                CardTitle(stringResource(R.string.appearance_mode))
                Spacer(Modifier.height(20.dp))
                ButtonGroup(
                    listOf(
                        KeyboardStyle.MODE_SYSTEM to stringResource(R.string.appearance_theme_system),
                        KeyboardStyle.MODE_LIGHT to stringResource(R.string.appearance_theme_light),
                        KeyboardStyle.MODE_DARK to stringResource(R.string.appearance_theme_dark),
                        KeyboardStyle.MODE_BLACK to stringResource(R.string.appearance_theme_black),
                    ),
                    selected = mode,
                    onSelected = { mode = it },
                )
                Spacer(Modifier.height(16.dp))
                CardDescription(stringResource(R.string.appearance_mode_description))
            }
        }
        item {
            // One item, so that the accent colours open and close under the theme and push the rest along.
            Column {
                ThemeCard(theme, accent, surface, font, percent) { theme = it }
                AnimatedVisibility(
                    KeyboardStyle.theme(theme) == KeyboardStyle.THEME_CLASSIC,
                    enter = expandVertically(tween(ACCENT_MS), expandFrom = Alignment.Top) + fadeIn(tween(ACCENT_MS)),
                    exit = shrinkVertically(tween(ACCENT_MS), shrinkTowards = Alignment.Top) + fadeOut(tween(ACCENT_MS)),
                ) {
                    Column {
                        Spacer(Modifier.height(FlowSpacing.CARD_GAP.dp))
                        AccentCard(accent, surface) { accent = it }
                    }
                }
            }
        }
        item { FontCard(font) { font = it } }
        item {
            SettingsCard {
                StepperSlider(
                    label = stringResource(R.string.appearance_label_size),
                    value = percent.toFloat(),
                    min = KeyboardStyle.MIN_LABEL_PERCENT.toFloat(),
                    max = KeyboardStyle.MAX_LABEL_PERCENT.toFloat(),
                    step = 5f,
                    format = { percentFormat.format(it.toInt()) },
                    onChange = { labelSize = it.toInt().toString() },
                )
            }
        }
        item {
            SwitchCard(
                stringResource(R.string.appearance_split),
                stringResource(ImeR.string.flow_split_keyboard_summary),
                split,
                { split = it },
            )
        }
        item {
            // Each screen of a foldable has its own switch; this page shows the one it is on.
            val foldable = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) }
            var numbers by rememberBooleanPref(NumberRow.prefKey(smallestScreenWidthDp(context)), false)
            SwitchCard(
                stringResource(R.string.appearance_number_row),
                stringResource(if (foldable) R.string.appearance_number_row_foldable else R.string.appearance_number_row_description),
                numbers,
                { numbers = it },
            )
        }
        item { PlacementCard(resumes) }
        item {
            NavCard(
                stringResource(R.string.appearance_custom_styles),
                stringResource(R.string.appearance_custom_styles_description),
            ) { OldScreens.open(context, OldScreen.CUSTOM_INPUT_STYLES) }
        }
    }
}

/** The whole screen's smallest width in dp, also when this app has only a part of it, as the keyboard sees it. */
internal fun smallestScreenWidthDp(context: Context): Int {
    val screen = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
    return (minOf(screen.width(), screen.height()) / context.resources.displayMetrics.density).toInt()
}

/** The colours of the keyboard with these settings. */
@Composable
private fun rememberKeyColors(theme: String, accent: String, surface: String): KeyPreviewColors {
    val context = LocalContext.current
    return remember(theme, accent, surface) {
        KeyPreviewColors(KeyboardStyle.keyboardTheme(context, theme, accent, surface))
    }
}

/** The themes, each as a tiny keyboard in its own colours, light or dark, with the font and label size as they are now. */
@Composable
internal fun ThemeCard(theme: String, accent: String, surface: String, font: String, percent: Int, onSelected: (String) -> Unit) {
    val context = LocalContext.current
    val family = remember(font) { KeyboardStyle.typefaceFor(context, font)?.let { FontFamily(it) } }
    val names = stringArrayResource(ImeR.array.flow_theme_names)
    val values = stringArrayResource(ImeR.array.flow_theme_values)
    val descriptions = stringArrayResource(R.array.appearance_theme_descriptions)
    val chosen = KeyboardStyle.theme(theme)
    SettingsCard {
        CardTitle(stringResource(R.string.appearance_theme))
        Spacer(Modifier.height(16.dp))
        // Rows of three for a screen reader. selectableGroup() would count them as one row, and wrongly.
        val rows = values.indices.chunked(3)
        Column(
            Modifier.semantics { collectionInfo = CollectionInfo(rows.size, 3) },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { i ->
                        ThemeTile(
                            names[i],
                            rememberKeyColors(values[i], accent, surface),
                            family,
                            percent,
                            values[i] == chosen,
                            Modifier.weight(1f).semantics { collectionItemInfo = CollectionItemInfo(i / 3, 1, i % 3, 1) },
                        ) { onSelected(values[i]) }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        CardDescription(descriptions[values.indexOf(chosen)])
    }
}

@Composable
private fun ThemeTile(
    name: String,
    colors: KeyPreviewColors,
    family: FontFamily?,
    percent: Int,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val p = LocalFlowPalette.current
    val shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp)
    val key = RoundedCornerShape(4.dp)
    Column(
        modifier.clip(shape).selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.backdrop)
                .border(if (selected) 2.dp else 1.dp, if (selected) p.accent else colors.border, shape)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("a", "b", "c").forEach { letter ->
                    Box(
                        Modifier.weight(1f).height(24.dp).background(colors.letterKey, key).border(1.dp, colors.keyOutline, key),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(letter, color = colors.keyText, fontFamily = family, fontSize = (13f * percent / 100f).sp, lineHeight = 22.sp, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.weight(2f).height(14.dp).background(colors.letterKey, key).border(1.dp, colors.keyOutline, key))
                Box(Modifier.weight(1f).height(14.dp).background(colors.keyAccent, key))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            name,
            style = FlowText.label,
            color = if (selected) p.cardTitle else p.cardDescription,
            maxLines = 1,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

@Composable
internal fun AccentCard(accent: String, surface: String, onSelected: (String) -> Unit) {
    val p = LocalFlowPalette.current
    val names = stringArrayResource(ImeR.array.flow_accent_names)
    val values = stringArrayResource(ImeR.array.flow_accent_values)
    SettingsCard {
        CardTitle(stringResource(R.string.appearance_accent))
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
            values.forEachIndexed { i, value ->
                val colour = rememberKeyColors(KeyboardStyle.THEME_CLASSIC, value, surface).accent
                val selected = value == accent
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp))
                        .border(
                            BorderStroke(if (selected) 2.dp else 1.dp, if (selected) p.cardTitle else p.cardBorder),
                            RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp),
                        )
                        .padding(5.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colour)
                        .selectable(selected = selected, role = Role.RadioButton) { onSelected(value) }
                        .semantics { contentDescription = names[i] },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(FlowIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val index = values.indexOf(accent).coerceAtLeast(0)
        CardDescription(names[index] + ". " + stringResource(R.string.appearance_accent_description))
    }
}

/** The key font as a dropdown, each font shown in itself (teleprompter `_FontPicker`). */
@Composable
private fun FontCard(font: String, onSelected: (String) -> Unit) {
    val context = LocalContext.current
    val p = LocalFlowPalette.current
    val names = stringArrayResource(ImeR.array.flow_key_font_names)
    val values = stringArrayResource(ImeR.array.flow_key_font_values)
    val index = values.indexOf(font).coerceAtLeast(0)
    var open by remember { mutableStateOf(false) }
    val families = remember { values.map { v -> KeyboardStyle.typefaceFor(context, v)?.let { FontFamily(it) } } }
    val shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp)
    SettingsCard {
        CardTitle(stringResource(R.string.appearance_font))
        Spacer(Modifier.height(8.dp))
        CardDescription(stringResource(R.string.appearance_font_description))
        Spacer(Modifier.height(16.dp))
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(p.page)
                    .border(1.dp, p.cardBorder, shape)
                    .clickable(role = Role.DropdownList) { open = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(names[index], Modifier.weight(1f), fontFamily = families[index], fontWeight = FontWeight.Normal, fontSize = 16.sp, color = p.cardTitle)
                Icon(FlowIcons.ExpandMore, contentDescription = null, tint = p.cardMeta, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = shape) {
                values.forEachIndexed { i, value ->
                    DropdownMenuItem(
                        text = { Text(names[i], fontFamily = families[i], fontWeight = FontWeight.Normal, fontSize = 16.sp, color = p.cardTitle) },
                        trailingIcon = if (value == font) {
                            { Icon(FlowIcons.Check, contentDescription = null, tint = p.accent) }
                        } else {
                            null
                        },
                        onClick = {
                            open = false
                            onSelected(value)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlacementCard(resumes: Int) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val changed = remember(resumes, version) { KeyboardPlacement.anyChanged(context) }
    SettingsCard {
        CardTitle(stringResource(R.string.appearance_placement))
        Spacer(Modifier.height(8.dp))
        CardDescription(stringResource(R.string.appearance_placement_description))
        Spacer(Modifier.height(16.dp))
        if (changed) {
            FlowOutlinedButton(
                stringResource(R.string.appearance_placement_reset),
                onClick = {
                    KeyboardPlacement.resetAll(context)
                    version++
                },
            )
        } else {
            Text(stringResource(R.string.appearance_placement_none), style = FlowText.cardMeta, color = LocalFlowPalette.current.cardDescription)
        }
    }
}
