package dev.flowtype.settings.pages

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.unit.dp
import dev.flowtype.ime.Dictation
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.flowtype.ime.ScreenReader
import dev.flowtype.models.InstalledModel
import dev.flowtype.models.LanguageChoice
import dev.flowtype.models.ModelDownloads
import dev.flowtype.models.Problem
import dev.flowtype.models.SelfTest
import dev.flowtype.models.UpdateCheck
import dev.flowtype.models.VoiceSize
import dev.flowtype.models.VoiceState
import dev.flowtype.settings.R
import dev.flowtype.settings.rememberBooleanPref
import dev.flowtype.settings.rememberStringPref
import dev.flowtype.settings.ui.ButtonGroup
import dev.flowtype.settings.ui.searchTarget
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardDivider
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowButton
import dev.flowtype.settings.ui.FlowChoice
import dev.flowtype.settings.ui.FlowOutlinedButton
import dev.flowtype.settings.ui.FlowProgress
import dev.flowtype.settings.ui.FlowText
import dev.flowtype.settings.ui.LocalFlowPalette
import dev.flowtype.settings.ui.SwitchRow
import dev.flowtype.settings.ui.ReadingCard
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.NavCard
import dev.flowtype.settings.ui.SettingsPage
import dev.flowtype.settings.ui.SwitchCard
import dev.flowtype.settings.ui.SwitchRow
import dev.flowtype.settings.pages.VoiceStatus.Step
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether voice model downloads may use mobile data. Only the settings read it. */
internal const val PREF_MOBILE_DATA = "flow_voice_mobile_data"

private const val REFRESH_MS = 1_000L

private enum class AskVoice { CANCEL, DELETE, TO_LITE, TO_STANDARD, REMOVE_CHINESE }

/** The status, read again each second while the screen is visible, and whenever [changes] changes. */
@Composable
fun rememberVoiceStatus(changes: Int = 0): VoiceStatus? {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var status by remember { mutableStateOf<VoiceStatus?>(null) }
    LaunchedEffect(changes, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                status = withContext(Dispatchers.IO) { VoiceStatus.read(context) }
                delay(REFRESH_MS)
            }
        }
    }
    return status
}

/** What the user can do about the downloads, for the Voice models page and for setup. */
class VoiceActions(
    val downloads: ModelDownloads,
    val tests: SelfTest,
    private val mobile: MutableState<Boolean>,
    /** Changes something off the main thread, then shows the result at once. */
    val act: (() -> Unit) -> Unit,
    private val askForNotifications: () -> Unit,
) {
    val mobileData: Boolean get() = mobile.value

    /** Gets the bundle of this [size], or without one goes on with what was asked for. */
    fun download(size: VoiceSize? = null) {
        val any = mobileData
        act { downloads.start(any, size) }
        // Only for the progress notification: the download runs whatever the answer is.
        askForNotifications()
    }

    /** Adds the speech model for one more language. */
    fun addLanguage(language: String) {
        val any = mobileData
        act { downloads.addLanguage(language, any) }
        askForNotifications()
    }

    /** Gets another model for one that doesn't work on this phone. */
    fun replace() {
        val any = mobileData
        act { downloads.startReplacement(any) }
        askForNotifications()
    }

    fun pause() = act(downloads::pause)

    fun cancel() = act(downloads::cancel)

    fun useMobileData(on: Boolean, status: VoiceStatus) {
        mobile.value = on
        // A download that is under way follows the switch; a paused one when it continues.
        if (status.step == Step.WAITING || status.step == Step.DOWNLOADING) act { downloads.start(on) }
    }
}

@Composable
fun rememberVoiceActions(onChanged: () -> Unit): VoiceActions {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val mobile = rememberBooleanPref(PREF_MOBILE_DATA, false)
    val changed by rememberUpdatedState(onChanged)
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val actions = remember {
        VoiceActions(ModelDownloads(app), SelfTest(app), mobile, act = { action ->
            scope.launch {
                withContext(Dispatchers.IO) { action() }
                changed()
            }
        }) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    // Continues what Android dropped, once each time the page comes into view.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            withContext(Dispatchers.IO) {
                actions.downloads.resumeIfDropped()
                actions.tests.resumeIfDropped()
            }
        }
    }
    return actions
}

/** The voice models: download, update, test and delete them. Typing never depends on this page. */
@Composable
fun VoicePage(micRequests: Int, onBack: () -> Unit, onVocabulary: () -> Unit) {
    var changes by remember { mutableIntStateOf(0) }
    var ask by rememberSaveable { mutableStateOf<AskVoice?>(null) }
    val status = rememberVoiceStatus(changes)
    val actions = rememberVoiceActions { changes++ }
    val downloads = actions.downloads

    SettingsPage(stringResource(R.string.voice_title), onBack) {
        if (status == null) return@SettingsPage
        item {
            DownloadCard(status, actions, onCancel = { ask = AskVoice.CANCEL })
        }
        if (status.step != Step.UNSUPPORTED) {
            item { DictationCard(micRequests, modelsReady = status.step == Step.READY || status.asked?.adding != null) }
            if (status.installed == null || status.hasCleanup) item { CleanupCard() }
            item { NavCard(stringResource(R.string.vocabulary_title), stringResource(R.string.vocabulary_description), onVocabulary) }
        }
        // Not during a download, which must end or be cancelled first.
        if (status.installed != null && status.pickable.isNotEmpty() && (status.step == Step.READY || status.step == Step.UPDATE)) {
            item {
                ChangeCard(status) { ask = if (it == VoiceSize.LITE) AskVoice.TO_LITE else AskVoice.TO_STANDARD }
            }
        }
        val chinese = status.languages.firstOrNull { it.language == CHINESE }
        // Like the change of bundle, not during a download.
        if (chinese != null && (status.step == Step.READY || status.step == Step.UPDATE)) {
            item { ChineseCard(status, chinese, { actions.addLanguage(CHINESE) }, { ask = AskVoice.REMOVE_CHINESE }) }
        }
        if (status.installed != null) {
            item {
                InstalledCard(
                    status,
                    actions,
                    onCheck = if (downloads.canCheck) ({ actions.act(downloads::checkForUpdate) }) else null,
                    onDelete = { ask = AskVoice.DELETE },
                )
            }
        }
        item {
            ReadingCard(
                stringResource(R.string.voice_about_title),
                listOf(R.string.voice_about_1, R.string.voice_about_2, R.string.voice_about_3).map { stringResource(it) },
            )
        }
    }

    val asking = ask ?: return
    val (title, body, confirm) = when (asking) {
        AskVoice.CANCEL -> Triple(R.string.voice_cancel_title, R.string.voice_cancel_body, R.string.voice_cancel_confirm)
        AskVoice.DELETE -> Triple(R.string.voice_delete_title, R.string.voice_delete_body, R.string.voice_delete_confirm)
        AskVoice.TO_LITE -> Triple(R.string.voice_to_lite_title, R.string.voice_to_lite_body, R.string.voice_to_lite_confirm)
        AskVoice.TO_STANDARD -> Triple(R.string.voice_to_standard_title, R.string.voice_to_standard_body, R.string.voice_download)
        AskVoice.REMOVE_CHINESE -> Triple(R.string.voice_chinese_remove_title, R.string.voice_chinese_remove_body, R.string.voice_delete_confirm)
    }
    AlertDialog(
        onDismissRequest = { ask = null },
        title = { Text(stringResource(title)) },
        text = {
            // Only the change up has a size in its text; the others ignore it.
            val missing = status?.choices?.firstOrNull { it.size == VoiceSize.STANDARD }?.missing ?: 0
            val chineseToo = asking == AskVoice.TO_LITE && status?.modelFor(CHINESE) != null
            Text(
                stringResource(body, size(missing)) + if (chineseToo) " " + stringResource(R.string.voice_to_lite_chinese) else "",
                style = FlowText.cardBody,
            )
        },
        confirmButton = {
            TextButton({
                ask = null
                when (asking) {
                    AskVoice.CANCEL -> actions.cancel()
                    AskVoice.DELETE -> actions.act(downloads::delete)
                    AskVoice.TO_LITE -> actions.act(downloads::changeToLite)
                    AskVoice.TO_STANDARD -> actions.download(VoiceSize.STANDARD)
                    AskVoice.REMOVE_CHINESE -> actions.act { downloads.removeLanguage(CHINESE) }
                }
            }) { Text(stringResource(confirm)) }
        },
        dismissButton = {
            val change = asking == AskVoice.TO_LITE || asking == AskVoice.TO_STANDARD
            TextButton({ ask = null }) { Text(stringResource(if (change) R.string.voice_setup_dismiss else R.string.voice_keep)) }
        },
    )
}

@Composable
private fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** What can be downloaded, or how the download is going. */
@Composable
private fun DownloadCard(status: VoiceStatus, actions: VoiceActions, onCancel: () -> Unit) {
    val step = status.step
    SettingsCard {
        CardTitle(
            stringResource(
                when (step) {
                    Step.UNSUPPORTED -> R.string.voice_unsupported_title
                    Step.NO_LIST -> R.string.voice_no_list_title
                    Step.OFFER -> R.string.voice_offer_title
                    Step.WAITING -> R.string.voice_waiting_title
                    Step.DOWNLOADING -> R.string.voice_downloading_title
                    Step.PAUSED -> R.string.voice_paused_title
                    Step.FAILED -> R.string.voice_failed_title
                    Step.UPDATE -> R.string.voice_update_title
                    Step.READY -> readyTitle(status)
                },
            ),
        )
        Spacer(Modifier.height(8.dp))
        DownloadDetails(status, actions::download, actions::pause, onCancel, onReplace = actions::replace)
        // Later this is in the Installed card, which isn't there before the first download is done.
        if (status.installed == null && step != Step.UNSUPPORTED && step != Step.NO_LIST) {
            Spacer(Modifier.height(12.dp))
            MobileDataRow(status, actions)
        }
    }
}

/** Whether downloads may use mobile data. */
@Composable
internal fun MobileDataRow(status: VoiceStatus, actions: VoiceActions) {
    SwitchRow(
        stringResource(R.string.voice_mobile_data),
        stringResource(R.string.voice_mobile_data_description),
        actions.mobileData,
        { on -> actions.useMobileData(on, status) },
    )
}

/** The download card below its title, which setup shows too, with [onSkip] as "Not now". */
@Composable
internal fun DownloadDetails(
    status: VoiceStatus,
    onDownload: (VoiceSize?) -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onSkip: (() -> Unit)? = null,
    onReplace: () -> Unit = {},
) {
    val step = status.step
    val download = status.download
    val available = status.available
    CardDescription(
        when (step) {
            Step.UNSUPPORTED -> stringResource(R.string.voice_unsupported)
            Step.NO_LIST -> stringResource(R.string.voice_no_list)
            Step.OFFER -> stringResource(if (status.pickable.isEmpty()) R.string.voice_offer else R.string.voice_offer_choice)
            Step.UPDATE -> stringResource(R.string.voice_update)
            Step.READY -> stringResource(readyText(status))
            Step.FAILED -> stringResource(problemText(download.problem))
            Step.PAUSED -> stringResource(R.string.voice_paused)
            Step.WAITING -> stringResource(
                when {
                    download.problem != null -> problemText(download.problem)
                    status.asked?.mobileData == true -> R.string.voice_waiting_any
                    else -> R.string.voice_waiting_wifi
                },
            )
            Step.DOWNLOADING -> stringResource(R.string.voice_downloading)
        },
    )
    if (status.asked?.isReplacement == true) {
        Spacer(Modifier.height(8.dp))
        CardDescription(stringResource(R.string.voice_replacement))
    }
    val moving = step == Step.WAITING || step == Step.DOWNLOADING
    if (moving || ((step == Step.PAUSED || step == Step.FAILED) && download.total > 0)) {
        Spacer(Modifier.height(16.dp))
        // Nothing moves while it waits, so the bar doesn't pretend to.
        FlowProgress(status.progress ?: if (step == Step.DOWNLOADING) null else 0f)
        if (download.total > 0) {
            Spacer(Modifier.height(8.dp))
            Meta(stringResource(R.string.voice_progress, size(download.done), size(download.total)))
        }
    }
    var picked by rememberSaveable { mutableStateOf<VoiceSize?>(null) }
    val chosen = if (step == Step.OFFER) status.chosen(picked) else null
    if (step == Step.OFFER && status.pickable.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        VoiceChoiceList(status, chosen?.size) { picked = it }
        Spacer(Modifier.height(4.dp))
    }
    val other = status.offered
    val bytes = chosen?.missing ?: other?.bytes ?: available?.bytes
    val fits = chosen?.let(status::fits) ?: other?.let { status.storage.free >= it.bytes + VoiceStatus.PREPARED_BYTES } ?: status.fits
    if ((step == Step.OFFER || step == Step.UPDATE || other != null) && bytes != null) {
        Spacer(Modifier.height(8.dp))
        Meta(stringResource(R.string.voice_sizes, size(bytes), size(status.storage.free)))
        if (!fits) {
            Spacer(Modifier.height(8.dp))
            CardDescription(stringResource(R.string.voice_no_room, size(bytes + VoiceStatus.PREPARED_BYTES)))
        }
    }
    val button = when (step) {
        Step.OFFER -> R.string.voice_download
        Step.UPDATE -> R.string.voice_update_button
        Step.PAUSED -> R.string.voice_continue
        Step.FAILED -> R.string.voice_retry
        else -> if (other != null) R.string.voice_replace_button else null
    }
    if (button == null && !moving && onSkip == null) return
    Spacer(Modifier.height(16.dp))
    Buttons {
        if (button != null) {
            FlowButton(stringResource(button), { if (other != null) onReplace() else onDownload(chosen?.size) },
                enabled = fits || (step != Step.OFFER && step != Step.UPDATE && other == null))
        }
        if (moving) FlowOutlinedButton(stringResource(R.string.voice_pause), onPause)
        if (moving || step == Step.PAUSED || step == Step.FAILED) {
            FlowOutlinedButton(stringResource(R.string.voice_cancel), onCancel)
        }
        if (onSkip != null) FlowOutlinedButton(stringResource(R.string.voice_setup_dismiss), onSkip)
    }
}

private fun readyTitle(status: VoiceStatus): Int = when {
    status.voice.phase == VoiceState.Phase.TESTING -> R.string.voice_testing_title
    status.voice.speech == null || (status.hasCleanup && status.voice.cleanup == null) -> R.string.voice_broken_title
    else -> R.string.voice_ready_title
}

@Composable
private fun readyText(status: VoiceStatus): Int = when {
    status.voice.phase == VoiceState.Phase.TESTING -> R.string.voice_testing
    status.offered != null -> if (status.voice.speech == null) R.string.voice_replace_speech else R.string.voice_replace_cleanup
    status.voice.speech == null -> R.string.voice_broken_speech
    status.hasCleanup && status.voice.cleanup == null -> R.string.voice_broken_cleanup
    ScreenReader.isOn(LocalContext.current) -> R.string.voice_ready_spoken
    else -> R.string.voice_ready
}

private fun problemText(problem: Problem?): Int = when (problem) {
    Problem.NETWORK -> R.string.voice_problem_network
    Problem.SERVER_BUSY -> R.string.voice_problem_busy
    Problem.NO_SPACE -> R.string.voice_problem_space
    Problem.BAD_FILE -> R.string.voice_problem_file
    Problem.SERVER, Problem.NO_LIST, null -> R.string.voice_problem_server
}

/** The bundles to pick from, each with what it does and what it takes; the recommended one says so. */
@Composable
private fun VoiceChoiceList(status: VoiceStatus, selected: VoiceSize?, onPick: (VoiceSize) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (choice in status.pickable) {
            val lite = choice.size == VoiceSize.LITE
            FlowChoice(
                title = stringResource(if (lite) R.string.voice_lite else R.string.voice_standard),
                description = stringResource(if (lite) R.string.voice_lite_description else R.string.voice_standard_description),
                meta = when {
                    !choice.fitsMemory -> stringResource(R.string.voice_choice_memory)
                    status.installed == null && choice.size == status.recommended ->
                        stringResource(R.string.voice_choice_recommended, size(choice.bytes))
                    else -> size(choice.bytes)
                },
                selected = choice.size == selected,
                enabled = choice.fitsMemory,
                onClick = { onPick(choice.size) },
            )
        }
    }
}

/** Changes between the bundles later. Up needs a download, down only deletes. */
@Composable
private fun ChangeCard(status: VoiceStatus, onChange: (VoiceSize) -> Unit) {
    val current = status.installed?.size
    SettingsCard {
        CardTitle(stringResource(R.string.voice_change_title))
        Spacer(Modifier.height(12.dp))
        VoiceChoiceList(status, current) {
            val choice = status.choices.first { c -> c.size == it }
            if (it != current && (it == VoiceSize.LITE || status.fits(choice))) onChange(it)
        }
        val up = status.choices.firstOrNull { it.size == VoiceSize.STANDARD }
        if (current == VoiceSize.LITE && up != null && up.fitsMemory && !status.fits(up)) {
            Spacer(Modifier.height(10.dp))
            CardDescription(stringResource(R.string.voice_no_room, size(up.missing + VoiceStatus.PREPARED_BYTES)))
        }
    }
}

/** Chinese, which the bundle's speech model doesn't know. The other languages are never offered: it knows them. */
private const val CHINESE = "zh"

/** The optional speech model for Chinese, which only the translator uses. */
@Composable
private fun ChineseCard(status: VoiceStatus, choice: LanguageChoice, onDownload: () -> Unit, onRemove: () -> Unit) {
    val model = status.modelFor(CHINESE)
    SettingsCard {
        CardTitle(stringResource(R.string.voice_chinese_title))
        Spacer(Modifier.height(8.dp))
        CardDescription(
            stringResource(
                when (model?.let(status::test)?.first) {
                    null -> R.string.voice_chinese
                    VoiceStatus.Test.WAITING -> R.string.voice_chinese_testing
                    VoiceStatus.Test.WORKS -> R.string.voice_chinese_ready
                    VoiceStatus.Test.FAILED -> R.string.voice_chinese_broken
                },
            ),
        )
        Spacer(Modifier.height(8.dp))
        if (model != null) {
            Spacer(Modifier.height(8.dp))
            Buttons { FlowOutlinedButton(stringResource(R.string.voice_delete), onRemove) }
            return@SettingsCard
        }
        if (!choice.fitsMemory) {
            CardDescription(stringResource(R.string.voice_choice_memory))
            return@SettingsCard
        }
        Meta(stringResource(R.string.voice_sizes, size(choice.missing), size(status.storage.free)))
        if (!status.fits(choice)) {
            Spacer(Modifier.height(8.dp))
            CardDescription(stringResource(R.string.voice_no_room, size(choice.missing + VoiceStatus.PREPARED_BYTES)))
        }
        Spacer(Modifier.height(16.dp))
        Buttons { FlowButton(stringResource(R.string.voice_download), onDownload, enabled = status.fits(choice)) }
    }
}

/** Each installed model, how it did in its test, and the space all of it takes. */
@Composable
private fun InstalledCard(status: VoiceStatus, actions: VoiceActions, onCheck: (() -> Unit)?, onDelete: () -> Unit) {
    val installed = status.installed ?: return
    SettingsCard {
        CardTitle(stringResource(R.string.voice_installed_title))
        Spacer(Modifier.height(12.dp))
        installed.models.forEachIndexed { i, model ->
            if (i > 0) CardDivider()
            ModelRow(model, status.test(model))
        }
        CardDivider()
        Meta(stringResource(R.string.voice_space, size(status.storage.models), size(status.storage.prepared), size(status.storage.free)))
        Spacer(Modifier.height(16.dp))
        Buttons {
            FlowOutlinedButton(stringResource(R.string.voice_test), { actions.act(actions.tests::restart) }, enabled = status.voice.phase != VoiceState.Phase.TESTING)
            if (onCheck != null) {
                FlowOutlinedButton(stringResource(R.string.voice_check), onCheck, enabled = status.check != UpdateCheck.RUNNING)
            }
            FlowOutlinedButton(stringResource(R.string.voice_delete), onDelete)
        }
        val checked = when (status.check) {
            UpdateCheck.NEVER -> null
            UpdateCheck.RUNNING -> R.string.voice_check_running
            UpdateCheck.DONE -> if (status.available == null) R.string.voice_check_none else null
            UpdateCheck.NEEDS_NEWER_APP -> R.string.voice_check_app
            UpdateCheck.FAILED -> R.string.voice_check_failed
        }
        if (onCheck != null && checked != null) {
            Spacer(Modifier.height(10.dp))
            Meta(stringResource(checked))
        }
        CardDivider()
        MobileDataRow(status, actions)
    }
}

@Composable
private fun ModelRow(model: InstalledModel, test: Pair<VoiceStatus.Test, String?>) {
    val p = LocalFlowPalette.current
    Text(model.name, style = FlowText.label, color = p.cardTitle)
    Spacer(Modifier.height(4.dp))
    CardDescription(
        stringResource(
                when {
                    model.language != null -> R.string.voice_role_chinese
                    model.role == "speech" -> R.string.voice_role_speech
                    else -> R.string.voice_role_cleanup
                },
                size(model.bytes),
            ),
    )
    Spacer(Modifier.height(4.dp))
    Meta(
        stringResource(
            when (test.first) {
                VoiceStatus.Test.WAITING -> R.string.voice_model_testing
                VoiceStatus.Test.FAILED -> R.string.voice_model_failed
                VoiceStatus.Test.WORKS -> when (test.second) {
                    "gpu" -> R.string.voice_model_gpu
                    "npu" -> R.string.voice_model_npu
                    else -> R.string.voice_model_cpu
                }
            },
        ),
    )
}

@Composable
private fun Meta(text: String) {
    Text(text, style = FlowText.cardMeta, color = LocalFlowPalette.current.cardMeta)
}

@Composable
private fun Buttons(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** Home's suggestion to get the models. It goes away for good with Not now. */
@Composable
fun VoiceSetupCard(status: VoiceStatus, onOpen: () -> Unit, onDismiss: () -> Unit) {
    SettingsCard {
        CardTitle(stringResource(R.string.voice_setup_title))
        Spacer(Modifier.height(8.dp))
        CardDescription(stringResource(R.string.voice_setup, size(status.available?.bytes ?: 0)))
        Spacer(Modifier.height(16.dp))
        Buttons {
            FlowButton(stringResource(R.string.voice_setup_open), onOpen)
            FlowOutlinedButton(stringResource(R.string.voice_setup_dismiss), onDismiss)
        }
    }
}

private const val PREF_MICROPHONE_REFUSED = "flow_microphone_refused"

internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Whether dictated text is cleaned after the stop (docs/phases/phase-4.md). The keyboard reads it at each start. */
@Composable
private fun CleanupCard() {
    var cleanup by rememberBooleanPref(Dictation.PREF_CLEANUP, true)
    SwitchCard(
        stringResource(R.string.cleanup_title),
        stringResource(R.string.cleanup_description),
        cleanup,
        { cleanup = it },
    )
}

/** The microphone permission, which only an activity can ask for. */
class Microphone(val allowed: Boolean, val refused: Boolean, val ask: () -> Unit)

@Composable
fun rememberMicrophone(): Microphone {
    val context = LocalContext.current
    var refused by rememberBooleanPref(PREF_MICROPHONE_REFUSED, false)
    fun granted() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    // Also when coming back from Android's app settings.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { allowed = granted() }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        // Android stops asking after the second refusal; then only its app settings can change it.
        refused = !ok && context.findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
    }
    return Microphone(allowed, refused) { ask.launch(Manifest.permission.RECORD_AUDIO) }
}

/** What the microphone is for, and the button that allows it; [onSkip] adds "Not now". */
@Composable
internal fun MicrophoneDetails(microphone: Microphone, onSkip: (() -> Unit)? = null) {
    val context = LocalContext.current
    CardDescription(
        stringResource(
            when {
                microphone.allowed -> R.string.dictation_allowed
                microphone.refused -> R.string.dictation_refused
                else -> R.string.dictation_needs_microphone
            },
        ),
    )
    if (microphone.allowed) return
    Spacer(Modifier.height(12.dp))
    Buttons {
        if (microphone.refused) {
            FlowButton(stringResource(R.string.dictation_open_app_settings), {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            })
        } else {
            FlowButton(stringResource(R.string.dictation_allow), microphone.ask)
        }
        if (onSkip != null) FlowOutlinedButton(stringResource(R.string.voice_setup_dismiss), onSkip)
    }
}

/**
 * Dictation's switch and the microphone permission, which FlowType asks for here and in setup, and
 * never from the keyboard. A tap on the mic key without it opens this page and asks at once ([micRequests]).
 */
@Composable
private fun DictationCard(micRequests: Int, modelsReady: Boolean) {
    var dictation by rememberBooleanPref(Dictation.PREF_DICTATION, true)
    // Until it is chosen, what the Push to Talk switch of before said.
    val pushToTalk by rememberBooleanPref(Dictation.PREF_PUSH_TO_TALK, Dictation.PUSH_TO_TALK_DEFAULT)
    var chosen by rememberStringPref(Dictation.PREF_MIC_KEY, "")
    val micKey = Dictation.micKey(chosen, pushToTalk)
    val microphone = rememberMicrophone()
    var asked by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(micRequests) {
        if (micRequests > asked) {
            asked = micRequests
            if (!microphone.allowed && !microphone.refused) microphone.ask()
        }
    }
    SwitchCard(
        stringResource(R.string.dictation_title),
        stringResource(
            when {
                ScreenReader.isOn(LocalContext.current) -> R.string.dictation_description_spoken
                micKey == Dictation.MIC_TALK -> R.string.dictation_description_push
                micKey == Dictation.MIC_TAP -> R.string.dictation_description_tap
                else -> R.string.dictation_description
            },
        ),
        dictation,
        { dictation = it },
    ) {
        Column {
            // A screen reader's double tap can't be held, so with one the key is always the same.
            if (!ScreenReader.isOn(LocalContext.current)) {
                val title = stringResource(R.string.dictation_mic_title)
                Text(
                    title,
                    Modifier.searchTarget(title),
                    style = FlowText.label,
                    color = if (dictation) LocalFlowPalette.current.cardTitle else LocalFlowPalette.current.cardDescription,
                )
                Spacer(Modifier.height(12.dp))
                ButtonGroup(
                    listOf(
                        Dictation.MIC_TAP to stringResource(R.string.dictation_mic_tap),
                        Dictation.MIC_HOLD to stringResource(R.string.dictation_mic_hold),
                        Dictation.MIC_TALK to stringResource(R.string.dictation_mic_talk),
                    ),
                    selected = micKey,
                    onSelected = { if (dictation) chosen = it },
                    enabled = dictation,
                    maxLines = 2,
                )
                Spacer(Modifier.height(12.dp))
                CardDescription(
                    stringResource(
                        when (micKey) {
                            Dictation.MIC_TAP -> R.string.dictation_mic_tap_description
                            Dictation.MIC_TALK -> R.string.dictation_mic_talk_description
                            else -> R.string.dictation_mic_hold_description
                        },
                    ),
                )
                Spacer(Modifier.height(12.dp))
            }
            MicrophoneDetails(microphone)
            if (!modelsReady) {
                Spacer(Modifier.height(12.dp))
                CardDescription(stringResource(R.string.dictation_no_models))
            }
        }
    }
}
