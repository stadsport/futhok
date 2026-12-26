package dev.flowtype.spike.mic

/** Messages between the keyboard and `:voice`. Only numbers and status cross over, never audio. */
object Protocol {
    // Keyboard to voice
    const val START = 1
    const val STOP = 2
    const val KILL = 3

    // Voice to keyboard
    const val LEVEL = 10
    const val STOPPED = 11
    const val NO_PERMISSION = 12
    const val ERROR = 13
    const val LOCKED = 14

    const val KEY_REQUESTED_AT = "requestedAt"
    const val KEY_START_MS = "startMs"
    const val KEY_RECORDED_MS = "recordedMs"
    const val KEY_DB = "db"
    const val KEY_ZERO_MS = "zeroMs"
    const val KEY_GAP_MS = "gapMs"
    const val KEY_SILENCED = "silenced"
    const val KEY_ERROR = "error"

    const val LOG_TAG = "FlowMicTest"
}
