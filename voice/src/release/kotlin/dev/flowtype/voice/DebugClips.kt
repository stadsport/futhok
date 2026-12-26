package dev.flowtype.voice

import android.content.Context

/** Release builds always use the microphone. */
internal object DebugClips {
    @Suppress("UNUSED_PARAMETER")
    fun input(context: Context, name: String?): AudioInput? = null
}
