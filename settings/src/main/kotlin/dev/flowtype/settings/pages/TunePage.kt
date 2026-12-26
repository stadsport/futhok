package dev.flowtype.settings.pages

import android.content.Context
import android.content.pm.PackageManager
import android.text.InputType
import android.util.TypedValue
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.flowtype.ime.ScreenReader
import dev.flowtype.ime.TapTargets
import dev.flowtype.ime.TapTuning
import dev.flowtype.settings.R
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowButton
import dev.flowtype.settings.ui.FlowOutlinedButton
import dev.flowtype.settings.ui.FlowProgress
import dev.flowtype.settings.ui.LocalFlowPalette
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage
import com.android.inputmethod.latin.R as ImeR

/** From this many percent of a key on, the result says that taps land off the middle. */
internal const val TUNE_CLEAR_PERCENT = 5

/** How far the tune-up is. Each of a foldable's screens keeps its own place. */
internal class Tuning(
    val sentences: Array<String>,
    val foldable: Boolean,
    private val here: MutableState<Int>,
    private val there: MutableState<Int>,
    private val missedState: MutableState<Boolean>,
) {
    var index by here
    var missed by missedState
    val done: Boolean get() = index >= sentences.size

    /** Whether the foldable's other screen is still to be tuned. */
    val otherLeft: Boolean get() = foldable && there.value < sentences.size
}

@Composable
internal fun rememberTuning(): Tuning {
    val context = LocalContext.current
    val foldable = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) }
    val big = smallestScreenWidthDp(context) >= 600
    val onBig = rememberSaveable { mutableStateOf(0) }
    val onSmall = rememberSaveable { mutableStateOf(0) }
    val missed = rememberSaveable { mutableStateOf(false) }
    val sentences = stringArrayResource(ImeR.array.flow_tuning_sentences)
    return Tuning(sentences, foldable, if (big) onBig else onSmall, if (big) onSmall else onBig, missed)
}

/**
 * The tune-up (docs/TYPING_EVAL.md, "Tune-up"): sentences to tap, from which the keyboard learns where
 * the user's fingers land ([TapTuning]).
 */
@Composable
fun TunePage(resumes: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val ready = remember(resumes) { setupState(context) == SetupState.READY }
    val tuning = rememberTuning()
    val spoken = ScreenReader.isOn(LocalContext.current)

    SettingsPage(stringResource(R.string.tune_title), onBack) {
        item {
            SettingsCard {
                when {
                    // Its taps are all in the middle of the key: there is nothing to tune.
                    spoken -> CardDescription(stringResource(R.string.tune_screen_reader))
                    !ready -> CardDescription(stringResource(R.string.tune_not_ready))
                    tuning.done -> {
                        TuneResult(tuning)
                        Spacer(Modifier.height(16.dp))
                        Row {
                            FlowButton(stringResource(R.string.tune_finish), onBack)
                            Spacer(Modifier.width(12.dp))
                            FlowOutlinedButton(stringResource(R.string.tune_again), { tuning.index = 0 })
                        }
                    }
                    else -> TuneSentence(tuning)
                }
            }
        }
        if (ready && !spoken && !tuning.done) item { SettingsCard { TuneAbout(tuning) } }
    }
}

/** The sentence to type now, with its field. */
@Composable
internal fun TuneSentence(tuning: Tuning) {
    // Asked for once more while the page changes.
    val index = tuning.index.coerceAtMost(tuning.sentences.lastIndex)
    CardDescription(stringResource(R.string.tune_progress, index + 1, tuning.sentences.size))
    Spacer(Modifier.height(8.dp))
    FlowProgress(index / tuning.sentences.size.toFloat())
    Spacer(Modifier.height(16.dp))
    CardTitle(tuning.sentences[index])
    TuneField(index) {
        tuning.missed = TapTuning.learned() == 0
        if (!tuning.missed) tuning.index = index + 1
    }
    if (tuning.missed) CardDescription(stringResource(R.string.tune_no_match))
}

@Composable
internal fun TuneAbout(tuning: Tuning) {
    CardDescription(stringResource(if (tuning.foldable) R.string.tune_about_foldable else R.string.tune_about))
}

/** Where the taps landed. */
@Composable
internal fun TuneResult(tuning: Tuning) {
    CardTitle(stringResource(R.string.tune_done))
    Spacer(Modifier.height(8.dp))
    CardDescription(
        listOfNotNull(
            offsetText(TapTargets.get(LocalContext.current).offsetPercent()),
            stringResource(R.string.tune_goes_on),
            if (tuning.otherLeft) stringResource(R.string.tune_other_screen) else null,
        ).joinToString(" "),
    )
}

@Composable
private fun offsetText(percent: IntArray): String {
    val (right, low) = percent
    val parts = listOfNotNull(
        if (low >= TUNE_CLEAR_PERCENT) stringResource(R.string.tune_low, low) else null,
        if (low <= -TUNE_CLEAR_PERCENT) stringResource(R.string.tune_high, -low) else null,
        if (right >= TUNE_CLEAR_PERCENT) stringResource(R.string.tune_right, right) else null,
        if (right <= -TUNE_CLEAR_PERCENT) stringResource(R.string.tune_left, -right) else null,
    )
    return when (parts.size) {
        0 -> stringResource(R.string.tune_middle)
        1 -> stringResource(R.string.tune_off, parts[0])
        else -> stringResource(R.string.tune_off, stringResource(R.string.tune_both, parts[0], parts[1]))
    }
}

/** A plain field, as Compose's can't ask the keyboard not to learn the sentences as the user's words. */
private class TuneEditText(context: Context) : EditText(context) {
    var sentence = -1
        private set
    var onEntered: () -> Unit = {}

    init {
        // No suggestions, corrections or capitals, so each letter stays as it was tapped.
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setHint(R.string.tune_field)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setOnEditorActionListener { _, _, _ ->
            val typed = text.isNotBlank()
            setText("")
            if (typed) onEntered()
            true
        }
    }

    fun ask(index: Int) {
        if (index == sentence) return
        sentence = index
        privateImeOptions = TapTuning.option(context, index)
        if (isAttachedToWindow) imm().restartInput(this)
    }

    private fun imm() = context.getSystemService(InputMethodManager::class.java)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestFocus()
    }

    /** The keyboard only comes up once the field can take it. */
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs)
        post { imm().showSoftInput(this, 0) }
        return connection
    }

    override fun onDetachedFromWindow() {
        imm().hideSoftInputFromWindow(windowToken, 0)
        // Android now looks for something else to focus, while Compose is still taking this field out.
        // Compose would measure the list for that and crash, so nothing gets the focus until it is done.
        rootView.findViewById<ViewGroup>(android.R.id.content)?.let {
            val before = it.descendantFocusability
            if (before != ViewGroup.FOCUS_BLOCK_DESCENDANTS) {
                it.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                it.post { it.descendantFocusability = before }
            }
        }
        super.onDetachedFromWindow()
    }
}

@Composable
private fun TuneField(index: Int, onEntered: () -> Unit) {
    val p = LocalFlowPalette.current
    AndroidView(
        factory = { TuneEditText(it) },
        modifier = Modifier.fillMaxWidth(),
        update = {
            it.setTextColor(p.cardTitle.toArgb())
            it.setHintTextColor(p.cardDescription.toArgb())
            it.backgroundTintList = android.content.res.ColorStateList.valueOf(p.accent.toArgb())
            it.onEntered = onEntered
            it.ask(index)
        },
    )
}
