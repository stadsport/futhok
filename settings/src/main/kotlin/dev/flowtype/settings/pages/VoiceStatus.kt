package dev.flowtype.settings.pages

import android.content.Context
import dev.flowtype.models.DownloadStatus
import dev.flowtype.models.InstalledBundle
import dev.flowtype.models.InstalledModel
import dev.flowtype.models.LanguageChoice
import dev.flowtype.models.ModelDownloads
import dev.flowtype.models.SelfTest
import dev.flowtype.models.Storage
import dev.flowtype.models.UpdateCheck
import dev.flowtype.models.VoiceChoice
import dev.flowtype.models.VoiceChoices
import dev.flowtype.models.VoiceSize
import dev.flowtype.models.VoiceState

/** What the Voice models page and the Home card show, read in one go. */
data class VoiceStatus(
    /** Whether the phone has the memory for voice. */
    val supported: Boolean,
    val download: DownloadStatus,
    val asked: ModelDownloads.Asked?,
    val available: ModelDownloads.Available?,
    val installed: InstalledBundle?,
    val voice: VoiceState,
    val storage: Storage,
    val check: UpdateCheck,
    /** The bundles this phone could have, the largest first. */
    val choices: List<VoiceChoice> = emptyList(),
    /** The languages with a speech model of their own, installed or not. */
    val languages: List<LanguageChoice> = emptyList(),
    /** Another model to download for one that doesn't work here, if the user wants it. */
    val replacement: ModelDownloads.Replacement? = null,
) {
    /** What the page's first card is about. */
    enum class Step { UNSUPPORTED, NO_LIST, OFFER, WAITING, DOWNLOADING, PAUSED, FAILED, UPDATE, READY }

    val step: Step
        get() = when (download.state) {
            DownloadStatus.State.WAITING -> Step.WAITING
            DownloadStatus.State.DOWNLOADING -> Step.DOWNLOADING
            DownloadStatus.State.PAUSED -> Step.PAUSED
            DownloadStatus.State.FAILED -> Step.FAILED
            DownloadStatus.State.IDLE, DownloadStatus.State.DONE -> when {
                installed != null -> if (available != null) Step.UPDATE else Step.READY
                !supported -> Step.UNSUPPORTED
                available == null -> Step.NO_LIST
                else -> Step.OFFER
            }
        }

    /** Whether what is available fits, with room for what the engines prepare on first use. */
    val fits: Boolean get() = available == null || storage.free >= available.bytes + PREPARED_BYTES

    /** The replacement to offer: only once the tests are done and nothing else is on the card. */
    val offered: ModelDownloads.Replacement?
        get() = replacement.takeIf { step == Step.READY && voice.phase == VoiceState.Phase.TESTED }

    fun fits(choice: VoiceChoice): Boolean = storage.free >= choice.missing + PREPARED_BYTES

    fun fits(choice: LanguageChoice): Boolean = storage.free >= choice.missing + PREPARED_BYTES

    /** The installed model for this language, or null. */
    fun modelFor(language: String): InstalledModel? = installed?.models?.firstOrNull { it.language == language }

    /** What the user can pick between; empty when there is only one bundle, so nothing to ask. */
    val pickable: List<VoiceChoice> get() = choices.takeIf { it.size > 1 }.orEmpty()

    val recommended: VoiceSize? get() = VoiceChoices.recommended(choices, storage.free)

    /** The bundle to download: what the user [picked], if the phone has the memory, else the recommended one. */
    fun chosen(picked: VoiceSize?): VoiceChoice? =
        choices.firstOrNull { it.size == picked && it.fitsMemory } ?: choices.firstOrNull { it.size == recommended }

    /** Whether the bundle has a model that cleans up the text, whether or not it works here. */
    val hasCleanup: Boolean get() = installed?.models?.any { it.role == "cleanup" } ?: false

    /** What the translator has to work with: it uses the model that cleans up dictation. */
    enum class Translator { READY, TESTING, BROKEN, MISSING, NO_MEMORY }

    val translator: Translator
        get() = when {
            hasCleanup && voice.cleanup != null -> Translator.READY
            hasCleanup && voice.phase == VoiceState.Phase.TESTING -> Translator.TESTING
            hasCleanup -> Translator.BROKEN
            !supported || choices.any { it.size == VoiceSize.STANDARD && !it.fitsMemory } -> Translator.NO_MEMORY
            else -> Translator.MISSING
        }

    /** From 0 to 1, or null while the size is not known. */
    val progress: Float?
        get() = if (download.total > 0) (download.done.toDouble() / download.total).toFloat().coerceIn(0f, 1f) else null

    enum class Test { WAITING, WORKS, FAILED }

    /** How a model did in its self-test, and where it runs if it works. */
    fun test(model: InstalledModel): Pair<Test, String?> {
        val working = (listOfNotNull(voice.speech, voice.cleanup) + voice.languages).firstOrNull { it.model.id == model.id }
        return when {
            working != null -> Test.WORKS to working.backend
            voice.phase == VoiceState.Phase.TESTING -> Test.WAITING to null
            else -> Test.FAILED to null
        }
    }

    /** Whether Home should suggest the models. Never when there is nothing the user could do. */
    val suggest: Boolean get() = step == Step.OFFER

    companion object {
        /** Room for what the engines prepare from the files. */
        const val PREPARED_BYTES = VoiceChoices.SPARE_BYTES

        /** Reads files; not for the main thread. */
        fun read(context: Context): VoiceStatus = ModelDownloads(context).let {
            VoiceStatus(it.supported(), it.status(), it.asked(), it.available(), it.installed(),
                SelfTest(context).state(), it.storage(), it.lastCheck(), it.choices(), it.languages(), it.replacement())
        }
    }
}
