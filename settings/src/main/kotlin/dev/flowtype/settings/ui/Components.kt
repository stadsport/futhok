package dev.flowtype.settings.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import dev.flowtype.settings.R

private val CardShape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp)

/**
 * A settings page (teleprompter `Subpage`): a plain header with a back arrow and title, over a
 * column of cards at most 640 dp wide, centred on the wide unfolded screen. With [aboveKeyboard]
 * the cards end where the keyboard begins, for pages with a text field further down.
 */
@Composable
fun SettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    aboveKeyboard: Boolean = false,
    bottomBar: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val p = LocalFlowPalette.current
    val list = rememberLazyListState()
    val target = LocalSearchTarget.current
    LaunchedEffect(target) { if (target != null && !target.reached) list.scrollTo(target) }
    Column(Modifier.fillMaxSize().background(p.page)) {
        Header(title, onBack)
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .then(if (aboveKeyboard) Modifier.imePadding() else Modifier),
            contentAlignment = Alignment.TopCenter,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LazyColumn(
                // Not seen while it goes through the page to what was searched for.
                modifier = Modifier.widthIn(max = FlowSpacing.PAGE_MAX_WIDTH.dp).fillMaxWidth().weight(1f)
                    .alpha(if (target?.reached == false) 0f else 1f),
                state = list,
                contentPadding = PaddingValues(
                    start = FlowSpacing.PAGE_SIDE.dp,
                    end = FlowSpacing.PAGE_SIDE.dp,
                    top = FlowSpacing.PAGE_TOP.dp,
                    bottom = FlowSpacing.PAGE_SIDE.dp +
                        if (bottomBar != null) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(FlowSpacing.CARD_GAP.dp),
                content = content,
            )
            // What stays in reach under the page, as setup's Back and Next: a rule, then the bar.
            if (bottomBar != null) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.appBarDivider))
                Box(
                    Modifier.widthIn(max = FlowSpacing.PAGE_MAX_WIDTH.dp).fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                        .padding(horizontal = FlowSpacing.PAGE_SIDE.dp, vertical = 8.dp),
                ) { bottomBar() }
            }
          }
        }
    }
}

/** The header: back arrow and title on the header colour, with a 1 dp rule under it. */
@Composable
fun Header(title: String, onBack: (() -> Unit)?) {
    val p = LocalFlowPalette.current
    Column(Modifier.fillMaxWidth().background(p.appBar).statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(FlowSpacing.HEADER_HEIGHT.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onBack) {
                    Icon(FlowIcons.Back, contentDescription = stringResource(R.string.settings_back), tint = p.onAppBar)
                }
            } else {
                Spacer(Modifier.width(16.dp))
            }
            Text(title, Modifier.semantics { heading() }, style = FlowText.headerTitle, color = p.onAppBar)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.appBarDivider))
    }
}

/**
 * An outlined card with a soft drop shadow (teleprompter `SettingsCard`): 12 dp corners, a 1 dp
 * outline and 20 dp padding. With [onClick] the whole card is one button.
 */
@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val p = LocalFlowPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .dropShadow(CardShape, Shadow(radius = 4.dp, color = p.shadow, offset = DpOffset(0.dp, 4.dp)))
            .clip(CardShape)
            .background(p.card)
            .border(BorderStroke(1.dp, p.cardBorder), CardShape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(FlowSpacing.CARD_PADDING.dp),
    ) {
        content()
    }
}

@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.searchTarget(text), style = FlowText.cardTitle, color = LocalFlowPalette.current.cardTitle)
}

/** Grey text under a title. */
@Composable
fun CardDescription(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = FlowText.cardBody, color = LocalFlowPalette.current.cardDescription)
}

/**
 * One setting inside a card (teleprompter `SettingRow`): a title over a description, with a
 * control, usually a switch, beside the description.
 */
@Composable
fun SettingRow(
    title: String,
    description: String?,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        CardTitle(title)
        if (description != null || trailing != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { if (description != null) CardDescription(description) }
                if (trailing != null) {
                    Spacer(Modifier.width(16.dp))
                    trailing()
                }
            }
        }
    }
}

/** A Material Flow switch: the accent track when on, a grey knob and outline when off. */
@Composable
fun FlowSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
    val p = LocalFlowPalette.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = p.onAccent,
            checkedTrackColor = p.accent,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = p.switchOff,
            uncheckedTrackColor = p.card,
            uncheckedBorderColor = p.switchOff,
        ),
    )
}

/**
 * A card holding one on/off setting. The whole card toggles it, and [expanded] shows extra
 * controls below while it is on (teleprompter `ToggleCard`). [below] is there on or off.
 */
@Composable
fun SwitchCard(
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    below: (@Composable () -> Unit)? = null,
    expanded: (@Composable () -> Unit)? = null,
) {
    SettingsCard {
        Column(
            Modifier.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        ) {
            SettingRow(title, description) {
                // The card handles taps, so the switch is only a picture of the state.
                FlowSwitch(checked, onCheckedChange = null, enabled = enabled)
            }
        }
        if (below != null) {
            Spacer(Modifier.height(12.dp))
            below()
        }
        if (checked && expanded != null) {
            Spacer(Modifier.height(16.dp))
            expanded()
        }
    }
}

/** Several settings under one heading, a thin rule between each. A null row is left out. */
@Composable
fun SectionCard(title: String, rows: List<(@Composable () -> Unit)?>) {
    SettingsCard {
        CardTitle(title, Modifier.semantics { heading() })
        Spacer(Modifier.height(10.dp))
        rows.filterNotNull().forEachIndexed { i, row ->
            if (i > 0) CardDivider(6.dp)
            row()
        }
    }
}

/** A card that opens another page: title, description and a chevron (teleprompter `NavCard`). */
@Composable
fun NavCard(title: String, description: String, onClick: () -> Unit) {
    val p = LocalFlowPalette.current
    SettingsCard(onClick = onClick) {
        CardTitle(title)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardDescription(description, Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            Icon(FlowIcons.ChevronRight, contentDescription = null, tint = p.cardTitle, modifier = Modifier.size(30.dp))
        }
    }
}

/**
 * A row of joined buttons for picking one of a few options (teleprompter `ButtonGroup`), such as
 * the theme. The selected one is filled. Labels of a few words may be given two lines ([maxLines])
 * where the row is narrow.
 */
@Composable
fun <T> ButtonGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    maxLines: Int = 1,
) {
    val p = LocalFlowPalette.current
    val shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp)
    Row(
        modifier
            .selectableGroup()
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .dropShadow(shape, Shadow(radius = 4.dp, color = p.shadow, offset = DpOffset(0.dp, 4.dp)))
            .clip(shape)
            .background(p.card)
            .border(1.dp, p.cardBorder, shape),
    ) {
        options.forEachIndexed { i, (value, label) ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(p.cardBorder))
            val isSelected = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .background(if (isSelected) p.cardBorder else Color.Transparent)
                    .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton) { onSelected(value) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = FlowText.segment.copy(
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = if (enabled) p.cardTitle else p.cardDescription,
                    maxLines = maxLines,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * A labelled slider with -/+ step buttons and the value beside the label (teleprompter
 * `StepperSlider`), with a light haptic tick on every step.
 */
// The custom thumb and track are still experimental in Material 3; they are only drawing.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepperSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    step: Float,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
    enabled: Boolean = true,
) {
    val p = LocalFlowPalette.current
    val haptics = LocalHapticFeedback.current
    fun set(v: Float) {
        val next = StepMath.snap(v, min, max, step)
        if (next == value) return
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onChange(next)
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f).searchTarget(label), style = FlowText.cardBody, color = p.cardMeta)
            Text(format(value), style = FlowText.label, color = p.cardTitle)
            Spacer(Modifier.width(12.dp))
            StepButton(FlowIcons.Remove, stringResource(R.string.settings_decrease, label), enabled && value > min) { set(value - step) }
            Spacer(Modifier.width(8.dp))
            StepButton(FlowIcons.Add, stringResource(R.string.settings_increase, label), enabled && value < max) { set(value + step) }
        }
        val colors = SliderDefaults.colors(
            thumbColor = p.accent,
            activeTrackColor = p.sliderActive,
            inactiveTrackColor = p.sliderInactive,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
        )
        Slider(
            value = value,
            onValueChange = { set(it) },
            valueRange = min..max,
            steps = (StepMath.steps(min, max, step) - 1).coerceAtLeast(0),
            enabled = enabled,
            // Spoken as shown, not as a share of the slider.
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = format(value)
            },
            colors = colors,
            // The teleprompter's look: a round accent handle on one 8 dp track, no stop dot.
            thumb = {
                Box(Modifier.size(20.dp).background(if (enabled) p.accent else p.switchOff, CircleShape))
            },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    modifier = Modifier.height(8.dp),
                    enabled = enabled,
                    colors = colors,
                    drawStopIndicator = null,
                    thumbTrackGapSize = 0.dp,
                    trackInsideCornerSize = 0.dp,
                )
            },
        )
    }
}

@Composable
private fun StepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalFlowPalette.current
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .border(1.dp, p.cardBorder, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) p.cardTitle else p.cardTitle.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A primary action: filled in the accent, 12 dp corners. */
@Composable
fun FlowButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalFlowPalette.current
    androidx.compose.material3.Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = p.accent,
            contentColor = p.onAccent,
            disabledContainerColor = p.cardBorder,
            disabledContentColor = p.cardDescription,
        ),
    ) {
        Text(text, style = FlowText.label)
    }
}

/** An outlined secondary action. */
@Composable
fun FlowOutlinedButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalFlowPalette.current
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp),
        border = BorderStroke(1.dp, if (enabled) p.panelBorder else p.cardBorder),
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
            contentColor = p.cardTitle,
            disabledContentColor = p.cardDescription,
        ),
    ) {
        Text(text, style = FlowText.label)
    }
}

/** A button that is only its words, for what is offered beside the main buttons. */
@Composable
fun FlowTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalFlowPalette.current
    androidx.compose.material3.TextButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp),
        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = p.cardDescription),
    ) {
        Text(text, style = FlowText.label, maxLines = 1)
    }
}

/**
 * An on/off setting inside a card, below the card's own setting: a title, an optional
 * description and a switch. The whole row toggles it.
 */
@Composable
fun SwitchRow(
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val p = LocalFlowPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.searchTarget(title), style = FlowText.label, color = if (enabled) p.cardTitle else p.cardDescription)
            if (description != null) {
                Spacer(Modifier.height(2.dp))
                Text(description, style = FlowText.cardMeta, color = p.cardDescription)
            }
        }
        Spacer(Modifier.width(16.dp))
        FlowSwitch(checked, onCheckedChange = null, enabled = enabled)
    }
}

/** One of a few choices, as an outlined block: the selected one has the accent's outline and a tick. */
@Composable
fun FlowChoice(title: String, description: String, meta: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalFlowPalette.current
    val shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) p.accent else p.cardBorder), shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = FlowText.label, color = if (enabled) p.cardTitle else p.cardDescription)
            Spacer(Modifier.height(4.dp))
            CardDescription(description)
            Spacer(Modifier.height(4.dp))
            Text(meta, style = FlowText.cardMeta, color = if (enabled) p.cardMeta else p.cardDescription)
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(20.dp)) {
            if (selected) Icon(FlowIcons.Check, contentDescription = null, tint = p.accent)
        }
    }
}

/** Progress from 0 to 1, or null while it is not known, on the slider's 8 dp track. */
@Composable
fun FlowProgress(progress: Float?, modifier: Modifier = Modifier) {
    val p = LocalFlowPalette.current
    val bar = modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
    if (progress == null) {
        LinearProgressIndicator(bar, color = p.accent, trackColor = p.sliderInactive)
    } else {
        LinearProgressIndicator({ progress }, bar, color = p.accent, trackColor = p.sliderInactive,
            gapSize = 0.dp, drawStopIndicator = {})
    }
}

/** A thin rule between groups inside a card. */
@Composable
fun CardDivider(space: Dp = 12.dp) {
    Box(Modifier.fillMaxWidth().padding(vertical = space).height(1.dp).background(LocalFlowPalette.current.divider))
}

/** A card of running text for reading pages (teleprompter `PrivacyScreen` sections). */
@Composable
fun ReadingCard(title: String, paragraphs: List<String>) {
    val p = LocalFlowPalette.current
    SettingsCard {
        CardTitle(title)
        paragraphs.forEach { text ->
            Spacer(Modifier.height(10.dp))
            Text(text, style = FlowText.cardBody, color = p.bodyText)
        }
    }
}
