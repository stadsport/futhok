package dev.flowtype.voice.client

import android.os.Bundle

/**
 * How a cleanup went, for the keyboard's record of the last dictations in debug builds
 * (docs/phases/phase-11.md, task 1). Counts, times and states only: nothing here can hold a word
 * of what was said.
 */
data class CleanupFacts(
    /** Words in the raw text. */
    val words: Int,
    /** The cleanup model was not loaded when the session began. */
    val cold: Boolean,
    /** After the final text: how long the cleanup waited for the model to load. */
    val loadWaitMs: Int,
    /** From the final text to the answer. */
    val tookMs: Int,
    /** The pieces the final text was cut into, and how many of them were cleaned before the stop. */
    val pieces: Int,
    val ahead: Int,
    /** Each piece's [VoiceProtocol.Cleanup], in order; what was cleaned after the stop is one piece. */
    val outcomes: List<VoiceProtocol.Cleanup>,
    /** The rule the first refused piece broke. */
    val refused: VoiceProtocol.Refused,
    val gpu: Boolean,
) {
    fun toBundle() = Bundle().apply {
        putInt("words", words)
        putBoolean("cold", cold)
        putInt("loadWaitMs", loadWaitMs)
        putInt("tookMs", tookMs)
        putInt("pieces", pieces)
        putInt("ahead", ahead)
        putIntArray("outcomes", outcomes.map { it.ordinal }.toIntArray())
        putInt("refused", refused.ordinal)
        putBoolean("gpu", gpu)
    }

    /** One line for the debug screen. */
    override fun toString() = listOf(
        "$words words",
        if (cold) "model cold" else "model loaded",
        "waited $loadWaitMs ms for it",
        "took $tookMs ms",
        "$ahead of $pieces pieces ahead",
        outcomes.joinToString("+") { it.name.lowercase() },
        if (refused == VoiceProtocol.Refused.NOTHING) "" else "refused: ${refused.name.lowercase()}",
        if (gpu) "gpu" else "cpu",
    ).filter { it.isNotEmpty() }.joinToString(", ")

    companion object {
        @JvmStatic
        fun from(bundle: Bundle?): CleanupFacts? {
            bundle ?: return null
            return CleanupFacts(
                bundle.getInt("words"), bundle.getBoolean("cold"), bundle.getInt("loadWaitMs"), bundle.getInt("tookMs"),
                bundle.getInt("pieces"), bundle.getInt("ahead"),
                (bundle.getIntArray("outcomes") ?: IntArray(0)).toList().mapNotNull { VoiceProtocol.Cleanup.entries.getOrNull(it) },
                VoiceProtocol.Refused.entries.getOrElse(bundle.getInt("refused")) { VoiceProtocol.Refused.NOTHING },
                bundle.getBoolean("gpu"),
            )
        }
    }
}
