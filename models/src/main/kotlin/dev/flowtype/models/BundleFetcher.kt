package dev.flowtype.models

import java.io.File

/** Downloads every file of a bundle, one after another. */
internal class BundleFetcher(
    private val folder: File,
    private val fetcher: FileFetcher,
    private val freeSpace: () -> Long = { folder.usableSpace },
) {
    /** The files of these models, each once: models can share a file. */
    fun files(manifest: ModelManifest, models: List<String>): List<ModelManifest.ModelFile> =
        models.flatMap { manifest.models.getValue(it).files.values }.distinct()
            .map { manifest.files.getValue(it) }.distinctBy { it.sha256 }

    /** [progress] gets the bytes that are here and the bytes needed, over all files. */
    fun fetch(files: List<ModelManifest.ModelFile>, progress: (Long, Long) -> Unit): FileFetcher.Result {
        val total = files.sumOf { it.size }
        folder.mkdirs()
        if (total - files.sumOf(fetcher::present) > freeSpace() - SPARE_SPACE) {
            return FileFetcher.Result.Failed(Problem.NO_SPACE)
        }
        for (file in files) {
            val others = files.filter { it !== file }.sumOf(fetcher::present)
            val result = fetcher.fetch(file) { progress(others + it, total) }
            if (result != FileFetcher.Result.Done) return result
        }
        progress(total, total)
        return FileFetcher.Result.Done
    }

    companion object {
        /** Left free, so a download never fills the phone. */
        const val SPARE_SPACE = 1024L * 1024 * 1024
    }
}
