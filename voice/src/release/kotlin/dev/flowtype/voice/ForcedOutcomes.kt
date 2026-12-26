package dev.flowtype.voice

import android.content.Context
import dev.flowtype.models.InstalledModel

/** Only debug builds can force the self-tests to fail. */
internal class ForcedOutcomes(@Suppress("UNUSED_PARAMETER") context: Context) {
    val limitMs: Long? = null

    fun of(@Suppress("UNUSED_PARAMETER") model: InstalledModel, @Suppress("UNUSED_PARAMETER") backend: String): Boolean? = null
}
