package dev.flowtype.voice.client

/**
 * Messages between the keyboard and the voice session in ":voice". Only text, numbers and states
 * cross over, never audio.
 */
object VoiceProtocol {
    /** In the voice module, which the keyboard does not include; its tests check the name. */
    const val SERVICE_CLASS = "dev.flowtype.voice.VoiceSessionService"

    // Keyboard to voice. Each carries the session number in arg1.
    const val START = 1
    /** Stop listening and send the text. */
    const val STOP = 2
    /** Stop listening and forget what was heard. */
    const val CANCEL = 3

    // Voice to keyboard, with the session number in arg1.
    /** Sound level in [KEY_LEVEL], about ten times a second. */
    const val LEVEL = 10
    /** A [State] in arg2. */
    const val STATE = 11
    /** The text so far, in [KEY_TEXT]; a later one replaces it. */
    const val PARTIAL = 12
    /**
     * The text heard, in [KEY_TEXT], with the [Ended] reason in arg2. The session is over, unless
     * [KEY_CLEANING] is true: then a [CLEANED] follows.
     */
    const val FINAL = 13
    /** A [Problem] in arg2. The session is over. */
    const val ERROR = 14
    /**
     * After a [FINAL] with [KEY_CLEANING]: the text to put in its place, in [KEY_TEXT], with the
     * [Cleanup] outcome in arg2. Unless it is [Cleanup.CLEANED], the text is the raw text. The session is over.
     */
    const val CLEANED = 15

    /** From the keyboard: load the models, as a dictation may follow. [KEY_CLEANUP] as in [START]. No reply. */
    const val WARM = 4

    /** From the keyboard: clean [KEY_TEXT], a dictation and its correction, without listening. Answered by [CLEANED]. */
    const val CLEAN = 5

    /**
     * From the keyboard: translate [KEY_TEXT] from [KEY_FROM] into [KEY_TO] (docs/phases/phase-8.md), answered by
     * [TRANSLATED]. A later one takes the place of one not answered yet. The number in arg1 has nothing to do with sessions.
     */
    const val TRANSLATE = 6
    /** From the keyboard: the translation asked for is no longer wanted. */
    const val STOP_TRANSLATING = 7
    /** From the keyboard: load the model that translates, as a [TRANSLATE] may follow. [NO_TRANSLATOR] if there is none. */
    const val WARM_TRANSLATOR = 8
    /** The translation in [KEY_TEXT], with a [Translation] outcome in arg2 and the request's number in arg1. */
    const val TRANSLATED = 16
    /** To [WARM_TRANSLATOR]: no model that can translate is installed, or none works on this phone. */
    const val NO_TRANSLATOR = 17

    const val KEY_TEXT = "text"
    /** In [TRANSLATE]: language tags, such as "en" and "es". */
    const val KEY_FROM = "from"
    const val KEY_TO = "to"
    /** From 0 (silence) to 1 (loud). */
    const val KEY_LEVEL = "level"
    /** In [START]: clean the text after the stop (docs/phases/phase-4.md). Off unless set. */
    const val KEY_CLEANUP = "cleanup"
    /** In [START] and [WARM]: the tag of the language that is spoken, if it is one of [OWN_SPEECH_MODEL]. */
    const val KEY_LANGUAGE = "language"
    /** In [START]: the user's own names and terms, a list of "Term" or "Term" TAB "sounds like, or like this". */
    const val KEY_VOCABULARY = "vocabulary"
    /** In [START]: the text goes into a field of one line, so the clean text gets no line breaks or final full stop. */
    const val KEY_SINGLE_LINE = "singleLine"
    /** In [FINAL]: a [CLEANED] follows. */
    const val KEY_CLEANING = "cleaning"
    /** In [CLEANED]: [CleanupFacts], how the cleanup went. Numbers and states only. */
    const val KEY_FACTS = "facts"
    /** Debug builds only: plays this file from the app's files folder instead of using the microphone. */
    const val KEY_DEBUG_CLIP = "debugClip"

    /** A session with no speech for this long stops by itself. */
    const val NO_SPEECH_SECONDS = 30

    enum class State { LOADING, LISTENING, TRANSCRIBING }

    /** Why a session ended with text. */
    enum class Ended {
        /** The user stopped it. */
        STOPPED,
        /** The phone locked or went to sleep. */
        LOCKED,
        /** Android took the microphone away, as when another app needs it. */
        SILENCED,
        /** It reached its longest length. */
        TOO_LONG,
        /** A debug clip ran out. */
        END_OF_CLIP,
        /** Nothing was said for [NO_SPEECH_SECONDS]. */
        NO_SPEECH,
    }

    /** What became of a cleanup. Only [CLEANED] changes the text. */
    enum class Cleanup {
        CLEANED,
        /** The model left the text as it was. */
        UNCHANGED,
        /** The clean text strayed too far from what was said ([KEY_TEXT] is the raw text). */
        DRIFTED,
        /** It took too long. */
        TIMED_OUT,
        /** No cleanup model is installed or none works on this phone. */
        NO_MODEL,
        /** The cleanup model failed to load or run. */
        FAILED,
    }

    /** Which of the drift guard's rules a refused cleanup broke: the first that applies. */
    enum class Refused {
        NOTHING,
        /** The model wrote nothing. */
        EMPTY,
        /** Too many words that were not said. */
        ADDED,
        /** More new words than said ones, as in an answer. */
        MOSTLY_NEW,
        /** Too many words added and lost together. */
        CHANGED,
        /** Too many words lost. */
        LOST,
        /** The words that took something back went, but not what they took back. */
        HALF_TAKEN_BACK,
        /** A name went missing. */
        NAME,
        /** A run of digits changed. */
        DIGITS,
        /** A spoken emoji was not written as asked. */
        EMOJI,
    }

    /** The languages that passed the benchmark, each to and from English (docs/phases/phase-8.md, decision 2). */
    @JvmField val TRANSLATOR_LANGUAGES = listOf("en", "es", "fr", "zh")

    /** Of these, the ones the bundle's speech model doesn't know: each has a model of its own, a download the user adds. */
    @JvmField val OWN_SPEECH_MODEL = listOf("zh")

    /** The longest text the translator takes, by [translationLength]: about 7 s on the Fold7 (docs/BENCHMARKS.md). */
    const val TRANSLATION_MAX_CHARS = 1000

    /** In characters, where a Chinese one, which says and takes more, counts as two. */
    fun translationLength(text: String) = text.sumOf { if (Character.isIdeographic(it.code)) 2L else 1L }

    /** What became of a translation. There is a text to show only with the first two. */
    enum class Translation {
        TRANSLATED,
        /** Translated, but a link, an address or a number may not have come through: the user should look. */
        CHECK,
        /** The model did something else with the text, such as answering it. */
        NOT_TRANSLATED,
        TOO_LONG,
        TIMED_OUT,
        /** No model that can translate is installed or none works on this phone. */
        NO_MODEL,
        FAILED,
    }

    enum class Problem {
        NO_PERMISSION,
        /** No speech model is installed or none works on this phone. */
        NO_MODELS,
        /** The speech model failed to load or run. */
        MODEL_FAILED,
        MICROPHONE_FAILED,
        /** The ":voice" process ended mid-session. Reported by [VoiceClient]. */
        PROCESS_DIED,
    }
}
