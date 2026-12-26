package dev.flowtype.voice

import android.app.Application

/** The app's own process for the voice models. A crash or a large model there cannot touch the keyboard. */
object VoiceProcess {
    const val SUFFIX = ":voice"

    internal fun isVoice(processName: String): Boolean = processName.endsWith(SUFFIX)

    /** Call before loading a model in the app. */
    fun require(processName: String = Application.getProcessName()) {
        check(isVoice(processName)) { "Models may only be loaded in the $SUFFIX process" }
    }
}
