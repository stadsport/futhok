package dev.flowtype.settings.pages

import dev.flowtype.models.VoiceState

/**
 * The pages of setup, in order (docs/phases/phase-5.md, task 5). The first asks for the colours,
 * the three before the last show what Futhok can do, and the last only says that it is done.
 */
enum class SetupStep {
    THEME, ENABLE, SWITCH, VOICE, MICROPHONE, MIC_KEY, TUNE, TOUR_LAYOUT, TOUR_CURSOR, TOUR_PRIVATE, FINISH;

    /** One of the pages that only show something. */
    val isTour get() = this == TOUR_LAYOUT || this == TOUR_CURSOR || this == TOUR_PRIVATE
}

/**
 * What each step shows, worked out from the phone's state each time and never stored, so setup
 * goes on wherever it was left. Only the user's "Not now" is remembered.
 */
object SetupSteps {
    enum class State {
        /** Something before it comes first. */
        LATER,

        /** The user's turn. */
        NOW,

        /** Goes on by itself; the steps after it don't wait. */
        RUNNING,
        DONE,
        SKIPPED,

        /** This phone or this version can't; the step says why. */
        UNAVAILABLE,
    }

    /** How far the voice models are, as setup sees it. */
    enum class Voice { UNAVAILABLE, OFFER, STUCK, RUNNING, WORKS, BROKEN }

    fun voice(status: VoiceStatus): Voice = when (status.step) {
        VoiceStatus.Step.UNSUPPORTED, VoiceStatus.Step.NO_LIST -> Voice.UNAVAILABLE
        VoiceStatus.Step.OFFER -> Voice.OFFER
        VoiceStatus.Step.WAITING, VoiceStatus.Step.DOWNLOADING -> Voice.RUNNING
        VoiceStatus.Step.PAUSED, VoiceStatus.Step.FAILED -> Voice.STUCK
        VoiceStatus.Step.UPDATE, VoiceStatus.Step.READY -> when {
            status.voice.speech != null -> Voice.WORKS
            status.voice.phase == VoiceState.Phase.TESTING -> Voice.RUNNING
            else -> Voice.BROKEN
        }
    }

    /** The tune-up on the screen that is in use. NONE: there is nothing to tune, as with a screen reader. */
    enum class Tune { NONE, OFFER, SKIPPED, DONE }

    /**
     * The pages that ask or show something and need nothing from the phone. Each is the user's turn
     * until they have gone on from it with Next.
     *
     * @param themeChosen whether the colours page was left with Next; null for no such page.
     * @param micKeyChosen the same for what the mic key does; null where there is nothing to choose,
     *   as with a screen reader. The page comes only once the microphone is allowed.
     * @param toured how many of the tour's pages were left with Next; null for no tour.
     */
    data class Extras(val themeChosen: Boolean? = null, val micKeyChosen: Boolean? = null, val toured: Int? = null) {
        companion object {
            val NONE = Extras()
        }
    }

    val TOUR = listOf(SetupStep.TOUR_LAYOUT, SetupStep.TOUR_CURSOR, SetupStep.TOUR_PRIVATE)

    /**
     * Each step's state; the microphone is left out when there is nothing to use it, and so is the
     * tune-up. [voice] is null until it has been read.
     */
    fun states(
        keyboard: SetupState,
        voice: Voice?,
        voiceSkipped: Boolean,
        microphone: Boolean,
        microphoneSkipped: Boolean,
        tune: Tune,
        extras: Extras = Extras.NONE,
    ): Map<SetupStep, State> {
        val out = linkedMapOf<SetupStep, State>()
        if (extras.themeChosen != null) out[SetupStep.THEME] = if (extras.themeChosen) State.DONE else State.NOW
        out[SetupStep.ENABLE] = if (keyboard == SetupState.NOT_ENABLED) State.NOW else State.DONE
        out[SetupStep.SWITCH] = when (keyboard) {
            SetupState.NOT_ENABLED -> State.LATER
            SetupState.NOT_CURRENT -> State.NOW
            SetupState.READY -> State.DONE
        }
        val ready = keyboard == SetupState.READY
        val models = when (voice) {
            null -> State.LATER
            Voice.UNAVAILABLE, Voice.BROKEN -> State.UNAVAILABLE
            Voice.WORKS -> State.DONE
            Voice.RUNNING -> State.RUNNING
            Voice.OFFER, Voice.STUCK -> if (voiceSkipped) State.SKIPPED else if (ready) State.NOW else State.LATER
        }
        out[SetupStep.VOICE] = models
        if (models != State.UNAVAILABLE && models != State.SKIPPED) {
            out[SetupStep.MICROPHONE] = when {
                microphone -> State.DONE
                microphoneSkipped -> State.SKIPPED
                ready && (models == State.RUNNING || models == State.DONE) -> State.NOW
                else -> State.LATER
            }
            // What the key does is asked of whoever will use it: not after "Not now".
            if (extras.micKeyChosen != null && !microphoneSkipped) {
                out[SetupStep.MIC_KEY] = when {
                    extras.micKeyChosen -> State.DONE
                    ready && microphone -> State.NOW
                    else -> State.LATER
                }
            }
        }
        if (tune != Tune.NONE) {
            out[SetupStep.TUNE] = when {
                !ready -> State.LATER
                tune == Tune.DONE -> State.DONE
                tune == Tune.SKIPPED -> State.SKIPPED
                else -> State.NOW
            }
        }
        if (extras.toured != null) {
            TOUR.forEachIndexed { i, step ->
                out[step] = if (!ready) State.LATER else if (i < extras.toured) State.DONE else State.NOW
            }
        }
        out[SetupStep.FINISH] = if (ready) State.NOW else State.LATER
        return out
    }

    /**
     * The page to show. [shown] was on screen last, null for none yet, and [before] was its state then.
     * A step that gets done or put off while it is on screen makes way for the next one; a page the
     * user went back to stays.
     */
    fun page(shown: SetupStep?, before: State?, states: Map<SetupStep, State>): SetupStep {
        val turn = states.entries.first { it.value == State.NOW || it.value == State.LATER }.key
        if (shown == null) return turn
        val state = states[shown]
        val over = state == State.DONE && (before == State.NOW || before == State.LATER) || state == State.SKIPPED && before == State.NOW
        return when {
            state == null || over -> states.entries.first { it.key > shown && it.value != State.DONE }.key
            // Something before it is needed after all, as when another keyboard was chosen meanwhile.
            state == State.LATER && turn < shown -> turn
            else -> shown
        }
    }

    /** Whether Next on this page is what it asks for: a choice to confirm, or something only shown. */
    fun nextConfirms(step: SetupStep, state: State?): Boolean =
        state == State.NOW && (step == SetupStep.THEME || step == SetupStep.MIC_KEY || step.isTour)

    /** Whether there is a way on from this page other than doing what it asks. */
    fun hasNext(step: SetupStep, state: State?): Boolean =
        step != SetupStep.FINISH && state != null && state != State.NOW && state != State.LATER

    /**
     * Whether the settings open on setup: for someone new, and again if it was [begun], until it is
     * finished or put off. Never for someone who used Futhok before there was a setup.
     */
    /**
     * Whether the rest can be skipped, leaving everything as it comes: once Futhok is the keyboard
     * in use, which is all it needs to type, and until the closing page, which has Finish.
     */
    fun canSkip(keyboard: SetupState, step: SetupStep): Boolean = keyboard == SetupState.READY && step != SetupStep.FINISH

    fun opensFirst(begun: Boolean, finished: Boolean, keyboard: SetupState): Boolean =
        !finished && (begun || keyboard != SetupState.READY)
}
