package dev.flowtype.settings.pages

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import dev.flowtype.ime.Dictation
import dev.flowtype.ime.KeyboardStyle
import dev.flowtype.ime.ScreenReader
import dev.flowtype.settings.rememberStringPref
import dev.flowtype.settings.ui.ButtonGroup
import dev.flowtype.settings.ui.FlowTextButton
import dev.flowtype.ime.TapTargets
import dev.flowtype.settings.R
import dev.flowtype.settings.rememberBooleanPref
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardDivider
import dev.flowtype.settings.ui.FlowButton
import dev.flowtype.settings.ui.FlowIcons
import dev.flowtype.settings.ui.FlowOutlinedButton
import dev.flowtype.settings.ui.FlowSpacing
import dev.flowtype.settings.ui.FlowText
import dev.flowtype.settings.ui.LocalFlowPalette
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage
import dev.flowtype.settings.pages.SetupSteps.State
import dev.flowtype.settings.pages.SetupSteps.Tune
import dev.flowtype.settings.pages.SetupSteps.Voice

/** Whether setup was ever on screen, so that it goes on after a restart. */
internal const val PREF_SETUP_BEGUN = "flow_setup_begun"

/** Whether the user has finished setup or put it off. */
internal const val PREF_SETUP_FINISHED = "flow_setup_finished"
private const val PREF_MICROPHONE_SKIPPED = "flow_setup_microphone_skipped"

/** Whether setup's colours page, and its page for what the mic key does, were left with Next. */
private const val PREF_THEME_CHOSEN = "flow_setup_theme_chosen"
private const val PREF_MIC_KEY_CHOSEN = "flow_setup_mic_key_chosen"

/**
 * From the app icon to a tuned keyboard, one page for each step: pick the colours, turn Futhok on,
 * switch to it, get the voice models, allow the microphone, say what the mic key does, tune it, and
 * three pages on what else it can do. Voice and tuning can be put off, and what can't work on this
 * phone says why. Each page has its moving picture on top ([SetupPicture]).
 */
@Composable
fun SetupPage(resumes: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val keyboard = remember(resumes) { setupState(context) }
    var changes by remember { mutableIntStateOf(0) }
    val status = rememberVoiceStatus(changes)
    val actions = rememberVoiceActions { changes++ }
    val microphone = rememberMicrophone()
    var begun by rememberBooleanPref(PREF_SETUP_BEGUN, false)
    var finished by rememberBooleanPref(PREF_SETUP_FINISHED, false)
    LaunchedEffect(Unit) { if (!begun) begun = true }
    var voiceSkipped by rememberBooleanPref(PREF_VOICE_DISMISSED, false)
    var microphoneSkipped by rememberBooleanPref(PREF_MICROPHONE_SKIPPED, false)
    val adapts by rememberBooleanPref(TapTargets.PREF, true)
    val spoken = ScreenReader.isOn(context)
    val tuning = rememberTuning()
    var tuneSkipped by rememberSaveable { mutableStateOf(false) }
    var tuneStarted by rememberSaveable { mutableStateOf(false) }
    var themeChosen by rememberBooleanPref(PREF_THEME_CHOSEN, false)
    var micKeyChosen by rememberBooleanPref(PREF_MIC_KEY_CHOSEN, false)
    var toured by rememberSaveable { mutableIntStateOf(0) }
    val pushToTalk by rememberBooleanPref(Dictation.PREF_PUSH_TO_TALK, Dictation.PUSH_TO_TALK_DEFAULT)
    var micKeyPicked by rememberStringPref(Dictation.PREF_MIC_KEY, "")
    val micKey = Dictation.micKey(micKeyPicked, pushToTalk)
    val voice = status?.let(SetupSteps::voice)
    val states = SetupSteps.states(
        keyboard, voice, voiceSkipped, microphone.allowed, microphoneSkipped,
        when {
            spoken || !adapts -> Tune.NONE
            tuning.done -> Tune.DONE
            tuneSkipped -> Tune.SKIPPED
            else -> Tune.OFFER
        },
        // A screen reader's double tap can't be held, so with one there is nothing to choose.
        SetupSteps.Extras(themeChosen, micKeyChosen.takeIf { !spoken }, toured),
    )
    // The page on screen and its state then: once that changes, the next page comes by itself.
    var shown by rememberSaveable { mutableStateOf<SetupStep?>(null) }
    var before by rememberSaveable { mutableStateOf<State?>(null) }
    val page = SetupSteps.page(shown, before, states)
    SideEffect {
        shown = page
        before = states[page]
    }
    val open = { step: SetupStep ->
        tuneStarted = false
        shown = step
        before = states[step]
    }
    // Next on a page that asks or shows something: that is all it wants.
    val confirm = { step: SetupStep ->
        when (step) {
            SetupStep.THEME -> themeChosen = true
            SetupStep.MIC_KEY -> {
                micKeyPicked = micKey
                micKeyChosen = true
            }
            else -> toured = maxOf(toured, SetupSteps.TOUR.indexOf(step) + 1)
        }
    }
    val steps = states.keys.toList()
    val previous = steps.getOrNull(steps.indexOf(page) - 1)
    val finish = {
        finished = true
        onBack()
    }
    val leave = when {
        page == SetupStep.FINISH -> finish // as good as its button
        page == SetupStep.TUNE && tuneStarted -> ({ tuneStarted = false })
        previous != null -> ({ open(previous) })
        else -> onBack
    }
    BackHandler(onBack = leave)

    // Back, a way out and Next stay at the bottom of the screen, whatever the page's length.
    val bar: @Composable () -> Unit = {
        val state = states[page] ?: State.LATER
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            when {
                page == SetupStep.FINISH -> FlowButton(stringResource(R.string.setup_finish), finish, Modifier.weight(1f))
                page == SetupStep.TUNE && tuneStarted && state == State.NOW -> {
                    FlowOutlinedButton(stringResource(R.string.voice_setup_dismiss), { tuneSkipped = true })
                    Spacer(Modifier.weight(1f))
                }
                else -> {
                    // The sides are as wide as each other, so that the middle is the middle.
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (previous != null) FlowOutlinedButton(stringResource(R.string.settings_back), { open(previous) })
                    }
                    if (SetupSteps.canSkip(keyboard, page)) FlowTextButton(stringResource(R.string.setup_skip), finish)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        if (SetupSteps.nextConfirms(page, state)) {
                            FlowButton(stringResource(R.string.setup_next), { confirm(page) })
                        } else if (SetupSteps.hasNext(page, state)) {
                            val next = steps[steps.indexOf(page) + 1]
                            FlowButton(stringResource(R.string.setup_next), { open(next) })
                        } else if (page == SetupStep.ENABLE || page == SetupStep.SWITCH) {
                            // Every later step has its own "Not now".
                            FlowOutlinedButton(stringResource(R.string.setup_later), finish)
                        }
                    }
                }
            }
        }
    }
    SettingsPage(stringResource(R.string.setup_title), leave, aboveKeyboard = true, bottomBar = bar) {
        item(key = "progress") { Progress(steps.indexOf(page), steps.size - 1) }
        item(key = "page") {
            AnimatedContent(
                page,
                transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(PAGE_MS)) { way * it / 4 } + fadeIn(tween(PAGE_MS))) togetherWith
                        (slideOutHorizontally(tween(PAGE_MS)) { -way * it / 4 } + fadeOut(tween(PAGE_MS / 2)))
                },
                label = "page",
            ) { step ->
                val state = states[step] ?: State.LATER
                val name = stringResource(title(step))
                val number = stringResource(R.string.setup_progress, steps.indexOf(step) + 1, steps.size - 1)
                Column(
                    // A screen reader says it when the page comes up, also when it does by itself.
                    Modifier.semantics { paneTitle = if (step == SetupStep.FINISH) name else "$number. $name" },
                    verticalArrangement = Arrangement.spacedBy(FlowSpacing.CARD_GAP.dp),
                ) {
                    val tuningNow = step == SetupStep.TUNE && state == State.NOW && tuneStarted
                    val asks = step == SetupStep.THEME || step == SetupStep.MIC_KEY || step.isTour
                    StepHero(
                        step,
                        name,
                        // These have no state to tell: Next is all there is to do.
                        state.takeIf { !asks } ?: State.NOW,
                        intro = stringResource(R.string.setup_intro).takeIf { step == steps.first() },
                        // The sentence and the keys need the room.
                        small = tuningNow,
                        micKey = micKey,
                    )
                    val shows = when {
                        asks -> state != State.LATER && step != SetupStep.THEME
                        state == State.LATER || state == State.DONE -> false
                        else -> step != SetupStep.VOICE || status != null
                    }
                    if (step == SetupStep.THEME) ThemeStep()
                    if (shows) SettingsCard {
                        when (step) {
                            SetupStep.THEME -> {}
                            SetupStep.MIC_KEY -> MicKeyStep(micKey) { micKeyPicked = it }
                            SetupStep.TOUR_LAYOUT -> TourStep(R.string.setup_tour_layout)
                            SetupStep.TOUR_CURSOR -> TourStep(R.string.setup_tour_cursor)
                            SetupStep.TOUR_PRIVATE -> TourStep(R.string.setup_tour_private)
                            SetupStep.ENABLE -> if (state == State.NOW) EnableStep()
                            SetupStep.SWITCH -> if (state == State.NOW) SwitchStep()
                            SetupStep.VOICE -> if (status != null) {
                                when (state) {
                                    State.NOW, State.RUNNING -> {
                                        DownloadDetails(status, actions::download, actions::pause, actions::cancel, onSkip = {
                                            voiceSkipped = true
                                        }.takeIf { state == State.NOW })
                                        if (status.step == VoiceStatus.Step.OFFER || status.step == VoiceStatus.Step.WAITING) {
                                            Spacer(Modifier.height(12.dp))
                                            MobileDataRow(status, actions)
                                        }
                                    }
                                    State.UNAVAILABLE -> DownloadDetails(status, {}, {}, {})
                                    State.SKIPPED -> SkippedStep(R.string.setup_voice_skipped) { voiceSkipped = false }
                                    else -> {}
                                }
                            }
                            SetupStep.MICROPHONE -> when (state) {
                                State.NOW -> MicrophoneDetails(microphone, onSkip = { microphoneSkipped = true })
                                State.SKIPPED -> SkippedStep(R.string.setup_microphone_skipped) { microphoneSkipped = false }
                                else -> {}
                            }
                            SetupStep.TUNE -> when {
                                state == State.SKIPPED -> SkippedStep(R.string.setup_tune_skipped) { tuneSkipped = false }
                                state != State.NOW -> {}
                                tuneStarted -> TuneSentence(tuning)
                                else -> TuneOffer(tuning, onStart = { tuneStarted = true }, onSkip = { tuneSkipped = true })
                            }
                            SetupStep.FINISH -> FinishStep(
                                tuning = tuning.takeIf { !spoken && adapts },
                                spoken = spoken,
                                micKey = micKey,
                                dictation = voice == Voice.WORKS && microphone.allowed,
                                voiceComing = voice == Voice.RUNNING && microphone.allowed,
                                onTune = {
                                    if (tuning.done) tuning.index = 0
                                    tuneSkipped = false
                                    shown = SetupStep.TUNE
                                    before = State.NOW
                                    tuneStarted = true
                                },
                            )
                        }
                    }
                    if (tuningNow) SettingsCard { TuneAbout(tuning) }
                }
            }
        }
    }
}

private const val PAGE_MS = 250

private fun title(step: SetupStep): Int = when (step) {
    SetupStep.THEME -> R.string.setup_theme_title
    SetupStep.MIC_KEY -> R.string.setup_mic_key_title
    SetupStep.TOUR_LAYOUT -> R.string.setup_tour_layout_title
    SetupStep.TOUR_CURSOR -> R.string.setup_tour_cursor_title
    SetupStep.TOUR_PRIVATE -> R.string.setup_tour_private_title
    SetupStep.ENABLE -> R.string.setup_enable_title
    SetupStep.SWITCH -> R.string.setup_switch_title
    SetupStep.VOICE -> R.string.setup_voice_title
    SetupStep.MICROPHONE -> R.string.setup_microphone_title
    SetupStep.TUNE -> R.string.setup_tune_title
    SetupStep.FINISH -> R.string.setup_finish_title
}

/** How many steps there are and which one this is; on the last page all of them are done. */
@Composable
private fun Progress(index: Int, count: Int) {
    val p = LocalFlowPalette.current
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(count) { i ->
                Box(Modifier.weight(1f).height(4.dp).background(if (i <= index) p.accent else p.sliderInactive, CircleShape))
            }
        }
        if (index < count) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.setup_progress, index + 1, count),
                style = FlowText.cardMeta,
                color = p.cardDescription,
            )
        }
    }
}

private fun icon(step: SetupStep): ImageVector = when (step) {
    SetupStep.ENABLE -> FlowIcons.Keyboard
    SetupStep.SWITCH -> FlowIcons.Swap
    SetupStep.VOICE -> FlowIcons.Download
    SetupStep.MICROPHONE -> FlowIcons.Mic
    SetupStep.TUNE -> FlowIcons.Tune
    else -> FlowIcons.Check // these always have their picture
}

/**
 * The top of a page: the step's moving picture, or its icon with a tick once it is done, over its
 * name and how it stands.
 */
@Composable
private fun StepHero(step: SetupStep, title: String, state: State, intro: String?, small: Boolean, micKey: String) {
    val p = LocalFlowPalette.current
    val word = when (state) {
        State.DONE -> R.string.setup_state_done
        State.SKIPPED -> R.string.setup_state_skipped
        State.UNAVAILABLE -> R.string.setup_state_unavailable
        State.RUNNING -> R.string.setup_state_running
        State.NOW, State.LATER -> null
    }
    Column(
        Modifier.fillMaxWidth().padding(top = if (small) 0.dp else 10.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // A step that is done, put off or can't be: nothing is left to show how to do.
        val settled = state == State.DONE || state == State.SKIPPED || state == State.UNAVAILABLE
        if (!small && settled && step != SetupStep.FINISH) {
            Box(Modifier.size(64.dp).background(p.accent.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    if (state == State.DONE) FlowIcons.Check else icon(step),
                    contentDescription = null,
                    tint = p.accent,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
        } else if (!small) {
            SetupPicture(step, micKey)
            Spacer(Modifier.height(10.dp))
        }
        Column(Modifier.semantics(mergeDescendants = true) { heading() }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = if (small) FlowText.cardTitle else FlowText.pageTitle, color = p.cardTitle, textAlign = TextAlign.Center)
            if (word != null) {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(word), style = FlowText.label, color = p.accent)
            }
        }
        if (intro != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                intro,
                Modifier.padding(horizontal = 12.dp),
                style = FlowText.cardBody,
                color = p.cardDescription,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** The colours: light or dark, the theme, and Classic's accent, as on Appearance & Layout. */
@Composable
private fun ThemeStep() {
    val context = LocalContext.current
    var mode by rememberStringPref(KeyboardStyle.PREF_MODE, KeyboardStyle.DEFAULT_MODE)
    var theme by rememberStringPref(KeyboardStyle.PREF_THEME, KeyboardStyle.THEME_CLASSIC)
    var accent by rememberStringPref(KeyboardStyle.PREF_ACCENT, KeyboardStyle.DEFAULT_ACCENT)
    val font by rememberStringPref(KeyboardStyle.PREF_FONT, KeyboardStyle.FONT_DEFAULT)
    val surface = KeyboardStyle.surface(mode, isSystemInDarkTheme())
    SettingsCard {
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
        Spacer(Modifier.height(12.dp))
        CardDescription(stringResource(R.string.setup_theme_note))
    }
    ThemeCard(theme, accent, surface, font, KeyboardStyle.labelPercent(context)) { theme = it }
    if (KeyboardStyle.theme(theme) == KeyboardStyle.THEME_CLASSIC) AccentCard(accent, surface) { accent = it }
}

/** What the mic key does: three ways, each in a sentence; the picture above shows the chosen one. */
@Composable
private fun MicKeyStep(micKey: String, onPick: (String) -> Unit) {
    val p = LocalFlowPalette.current
    val shape = RoundedCornerShape(FlowSpacing.CARD_RADIUS.dp)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            Triple(Dictation.MIC_TAP, R.string.dictation_mic_tap, R.string.setup_mic_key_tap),
            Triple(Dictation.MIC_HOLD, R.string.dictation_mic_hold, R.string.setup_mic_key_hold),
            Triple(Dictation.MIC_TALK, R.string.dictation_mic_talk, R.string.setup_mic_key_talk),
        ).forEach { (value, name, text) ->
            val selected = value == micKey
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) p.accent else p.cardBorder), shape)
                    .selectable(selected = selected, role = Role.RadioButton) { onPick(value) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(name), style = FlowText.label, color = p.cardTitle)
                    Spacer(Modifier.height(4.dp))
                    CardDescription(stringResource(text))
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(20.dp)) {
                    if (selected) Icon(FlowIcons.Check, contentDescription = null, tint = p.accent)
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    CardDescription(stringResource(R.string.setup_mic_key_note))
}

/** One of the pages that show what else Futhok can do: a sentence or two under its picture. */
@Composable
private fun TourStep(text: Int) {
    CardDescription(stringResource(text))
}

@Composable
private fun EnableStep() {
    val context = LocalContext.current
    val p = LocalFlowPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(R.string.setup_enable_step_1, R.string.setup_enable_step_2, R.string.setup_enable_step_3).forEachIndexed { i, step ->
            Row(Modifier.semantics(mergeDescendants = true) {}) {
                Box(Modifier.size(22.dp).background(p.accent.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                    Text((i + 1).toString(), style = FlowText.cardMeta, color = p.accent, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.width(12.dp))
                CardDescription(stringResource(step), Modifier.weight(1f).padding(top = 1.dp))
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    FlowButton(stringResource(R.string.setup_enable_button), {
        SetupReturn.start()
        context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
    })
}

/** Whether the settings come back to the front by themselves once Futhok is turned on. */
internal object SetupReturn {
    const val LOOK_MS = 400L
    private const val GIVE_UP_MS = 3 * 60_000L

    var wanted = false
    var until = 0L
        private set

    fun start() {
        wanted = true
        until = SystemClock.elapsedRealtime() + GIVE_UP_MS
    }
}

@Composable
private fun SwitchStep() {
    val context = LocalContext.current
    CardDescription(stringResource(R.string.setup_switch_steps))
    Spacer(Modifier.height(16.dp))
    FlowButton(stringResource(R.string.setup_switch_button), { showKeyboardPicker(context) })
}

private fun showKeyboardPicker(context: Context) =
    context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()

/** A step the user has put off, with the way back to it. */
@Composable
private fun SkippedStep(text: Int, onUndo: () -> Unit) {
    CardDescription(stringResource(text))
    Spacer(Modifier.height(12.dp))
    FlowOutlinedButton(stringResource(R.string.setup_unskip), onUndo)
}

/** The offer to tune the keyboard to the user's taps ([TunePage] is the same from the settings). */
@Composable
private fun TuneOffer(tuning: Tuning, onStart: () -> Unit, onSkip: () -> Unit) {
    CardDescription(stringResource(R.string.setup_tune_offer, tuning.sentences.size))
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowButton(stringResource(R.string.setup_tune_start), onStart)
        FlowOutlinedButton(stringResource(R.string.voice_setup_dismiss), onSkip)
    }
}

/** The result of the tune-up, when to do it again, and how to dictate. [tuning] is null where there is none. */
@Composable
private fun FinishStep(tuning: Tuning?, spoken: Boolean, micKey: String, dictation: Boolean, voiceComing: Boolean, onTune: () -> Unit) {
    val rows = buildList<Pair<ImageVector, @Composable () -> Unit>> {
        if (tuning != null) {
            if (tuning.done) add(FlowIcons.Check to { TuneResult(tuning) })
            add(
                FlowIcons.Tune to {
                    CardDescription(stringResource(R.string.setup_tune_tip))
                    // A foldable's other screen, or one that was put off.
                    if (!tuning.done) {
                        Spacer(Modifier.height(12.dp))
                        FlowOutlinedButton(stringResource(R.string.setup_tune_screen), onTune)
                    }
                },
            )
        }
        if (spoken) add(FlowIcons.Keyboard to { CardDescription(stringResource(R.string.setup_try_typing_spoken)) })
        if (dictation || voiceComing) {
            add(
                FlowIcons.Mic to {
                    CardDescription(
                        stringResource(
                            when {
                                !dictation -> R.string.setup_try_voice_later
                                spoken -> R.string.setup_try_voice_spoken
                                micKey == Dictation.MIC_TAP -> R.string.setup_try_voice_tap
                                micKey == Dictation.MIC_HOLD -> R.string.setup_try_voice_hold
                                else -> R.string.setup_try_voice
                            },
                        ),
                    )
                },
            )
        }
    }
    val p = LocalFlowPalette.current
    rows.forEachIndexed { i, (icon, content) ->
        if (i > 0) CardDivider(14.dp)
        Row {
            Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.padding(top = 2.dp).size(20.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) { content() }
        }
    }
}
