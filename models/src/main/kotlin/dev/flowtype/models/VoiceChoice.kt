package dev.flowtype.models

/** Which bundle the user has or wants. */
enum class VoiceSize {
    /** Speech to text, and a model that cleans up the text. */
    STANDARD,

    /** Speech to text only: less to download, less memory. */
    LITE,
}

/** One of the bundles this phone could have. The numbers are bytes. */
data class VoiceChoice(
    val size: VoiceSize,
    val bytes: Long,
    /** What of it is still to be downloaded. */
    val missing: Long,
    val fitsMemory: Boolean,
)

/** A language this phone could understand with a model of its own. The numbers are bytes. */
data class LanguageChoice(
    /** Its tag, such as "zh". */
    val language: String,
    val bytes: Long,
    /** What of it is still to be downloaded. */
    val missing: Long,
    val fitsMemory: Boolean,
) {
    internal companion object {
        /** Adds [language] to the models that are [installed], also when one of those replaced another. */
        fun request(list: ModelManifest, installed: InstalledBundle, language: String, mobileData: Boolean): DownloadRequest {
            val models = installed.models.map { it.id }.filter { it != list.languages.getValue(language).model }
            // An old bundle whose models are gone from the list has to be updated along with this.
            if (!list.models.keys.containsAll(models)) {
                return DownloadRequest(installed.bundle, mobileData, paused = false, languages = (installed.languages + language).distinct())
            }
            return DownloadRequest(installed.bundle, mobileData, paused = false,
                DownloadRequest.Replacement(list.version, models + list.languages.getValue(language).model), listOf(language))
        }
    }
}

object VoiceChoices {
    /**
     * The largest bundle that has the memory and the room, [spare] included; without room for any,
     * the smallest that has the memory. Null when the phone has the memory for none.
     */
    fun recommended(choices: List<VoiceChoice>, free: Long, spare: Long = SPARE_BYTES): VoiceSize? {
        val possible = choices.filter(VoiceChoice::fitsMemory).sortedByDescending(VoiceChoice::bytes)
        return (possible.firstOrNull { free >= it.missing + spare } ?: possible.lastOrNull())?.size
    }

    /** For what the engines prepare from the files. Measured on the Fold7: 0.6 GB, or more if the cleanup model runs on the processor. */
    const val SPARE_BYTES = 1_000_000_000L
}
