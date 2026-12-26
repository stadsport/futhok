package dev.flowtype.models

import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A model that is installed and complete. */
data class InstalledModel(
    val id: String,
    val name: String,
    /** "speech", "cleanup", or [speechFor] a language that was added. */
    val role: String,
    /** Which of the app's engines runs it. */
    val engine: String,
    /** "cpu", "gpu" or "npu", in the order to try them. */
    val backends: List<String>,
    /** The files by the names the engine knows them by. */
    val files: Map<String, File>,
    val bytes: Long,
) {
    /** The one language it is for, if it was added for that. */
    val language: String? get() = role.substringAfter(SPEECH_FOR, "").ifEmpty { null }

    companion object {
        private const val SPEECH_FOR = "speech:"

        fun speechFor(language: String) = SPEECH_FOR + language
    }
}

/** The models in use, all from the same signed list. */
data class InstalledBundle(val version: Int, val bundle: String, val models: List<InstalledModel>) {
    val size: VoiceSize
        get() = if (bundle.substringAfterLast('-') == ModelManifest.LITE_BUNDLE) VoiceSize.LITE else VoiceSize.STANDARD

    /** The languages that were added. */
    val languages: List<String> get() = models.mapNotNull { it.language }
}

/** Bytes used by the model files, finished or not, and by what the engines prepared from them, and bytes free. */
data class Storage(val models: Long, val prepared: Long, val free: Long)

/**
 * Which models are in use. One small file, installed.json, says so, and replacing it is the only
 * step that switches from one bundle to the next: whoever reads it finds the old bundle or the new
 * one, never a mix. It holds everything a reader needs, so it does not depend on a later list.
 *
 * Two locks work across the app's processes:
 * - "use.lock": shared by everyone who has the models open ([lease]); held alone to delete files.
 * - "change.lock": held alone while the request or the installed bundle changes ([changing]).
 */
internal class Installation(
    private val root: File,
    private val step: (String) -> Unit = {},
    /** What the engines prepared from the files: weights and GPU programs, named after them. */
    private val prepared: File? = null,
) {
    val files = File(root, "files")
    val downloads = DownloadState(File(root, "download"))
    private val record = File(root, "installed.json")

    /** The installed bundle, or null when there is none or a file is missing. */
    fun current(): InstalledBundle? = try {
        if (record.exists()) read(JSONObject(record.readText())).takeIf(::complete) else null
    } catch (e: JSONException) {
        null
    } catch (e: IOException) {
        null
    }

    private fun complete(bundle: InstalledBundle) =
        bundle.models.all { model -> model.files.values.all(File::exists) && model.files.values.distinct().sumOf(File::length) == model.bytes }

    /**
     * Makes these models the current ones, if all their files are here and [stillWanted] holds.
     * The files were checked against the list when their downloads finished ([FileFetcher]).
     */
    fun install(manifest: ModelManifest, bundle: String, models: List<String>, stillWanted: () -> Boolean = { true }): Boolean =
        changing {
            val json = write(manifest, bundle, models)
            if (!stillWanted() || !complete(read(json))) return@changing false
            step("before the switch")
            replace(record, json.toString().toByteArray()) { step("the new record is written") }
            step("after the switch")
            downloads.request = null
            step("the request is done")
            true
        }

    /**
     * Goes on with only the installed models of these roles, as [bundle], and forgets any download.
     * Nothing is downloaded, so it works offline. The other files go when nothing uses them.
     * Does nothing and returns false if a role has no installed model.
     */
    fun reduce(bundle: String, roles: Set<String>): Boolean = keepOnly { installed ->
        bundle.takeIf { installed.models.map { it.role }.containsAll(roles) }?.let { it to roles }
    }

    /** Goes on without the model that was added for this [language], in the same way. */
    fun remove(language: String): Boolean = keepOnly { installed ->
        val role = InstalledModel.speechFor(language)
        val roles = installed.models.map { it.role }.toSet()
        if (role in roles) installed.bundle to roles - role else null
    }

    private fun keepOnly(choose: (InstalledBundle) -> Pair<String, Set<String>>?): Boolean {
        val reduced = changing {
            val (bundle, roles) = current()?.let(choose) ?: return@changing false
            val json = JSONObject(record.readText())
            val all = json.getJSONArray("models")
            val kept = JSONArray()
            for (i in 0 until all.length()) if (all.getJSONObject(i).getString("role") in roles) kept.put(all.getJSONObject(i))
            downloads.request = null
            downloads.status = DownloadStatus(DownloadStatus.State.IDLE)
            replace(record, json.put("bundle", bundle).put("models", kept).toString().toByteArray())
            true
        }
        if (reduced) clean()
        return reduced
    }

    /** Forgets the installed bundle at once. Its files go when nothing uses them. */
    fun delete() {
        changing {
            downloads.request = null
            record.delete()
            step("the record is deleted")
            downloads.status = DownloadStatus(DownloadStatus.State.IDLE)
        }
        clean()
    }

    /**
     * Deletes every file the installed bundle does not need. Does nothing while a download is
     * wanted, since its files are not in a bundle yet, or while someone has the models open.
     * Returns whether it could.
     */
    fun clean(): Boolean = changing {
        if (downloads.request != null) return@changing false
        val lock = lockAlone(File(root, USE_LOCK)) ?: return@changing false
        lock.use {
            // An unreadable record must not cost the user their files; a missing one means none are needed.
            val keep = if (record.exists()) {
                try {
                    read(JSONObject(record.readText())).models.flatMap { it.files.values }.map { it.name }.toSet()
                } catch (e: JSONException) {
                    return@changing false
                }
            } else {
                emptySet()
            }
            files.listFiles()?.filter { it.name !in keep }?.forEach {
                it.delete()
                step("deleted a file")
            }
            // Deletes a link itself, not the model it points to.
            prepared?.listFiles()?.filter { made -> keep.none(made.name::contains) }?.forEach { it.delete() }
        }
        true
    }

    /** What of [files] to fetch: when a language is added, not the installed ones, or its download would seem half done from the start. */
    fun notYetIn(request: DownloadRequest, files: List<ModelManifest.ModelFile>): List<ModelManifest.ModelFile> {
        if (request.adding == null) return files
        val here = current()?.models.orEmpty().flatMap { it.files.values }.map { it.name }.toSet()
        return files.filter { it.sha256 !in here }
    }

    /** How much of [wanted] is still to be downloaded, in bytes. */
    fun missing(wanted: List<ModelManifest.ModelFile>): Long = wanted.distinctBy { it.sha256 }.sumOf { file ->
        if (File(files, file.sha256).exists()) 0 else (file.size - File(files, "${file.sha256}.part").length()).coerceAtLeast(0)
    }

    fun storage(): Storage = Storage(
        models = files.listFiles().orEmpty().sumOf(File::length),
        // A link to a model takes no space of its own.
        prepared = prepared?.listFiles().orEmpty().filterNot { Files.isSymbolicLink(it.toPath()) }.sumOf(File::length),
        free = generateSequence(root) { it.parentFile }.first(File::exists).usableSpace,
    )

    /** The models, held open: no file is deleted until it is closed. Null when none are installed. */
    fun lease(): Lease? {
        // Within a change, so that it never meets clean() halfway.
        val (hold, bundle) = changing { Shared.hold(File(root, USE_LOCK)) to current() }
        if (bundle == null) {
            hold.close()
            return null
        }
        return Lease(bundle) {
            hold.close()
            clean()
        }
    }

    class Lease internal constructor(val bundle: InstalledBundle, private val release: () -> Unit) : Closeable {
        private var open = true

        @Synchronized
        override fun close() {
            if (open) release()
            open = false
        }
    }

    /** Runs [change] while no other thread or process changes anything. */
    fun <T> changing(change: () -> T): T = synchronized(CHANGE) {
        if (Thread.holdsLock(CHANGE) && depth > 0) return@synchronized change()
        root.mkdirs()
        RandomAccessFile(File(root, "change.lock"), "rw").use { file ->
            file.channel.lock().use {
                depth++
                try { change() } finally { depth-- }
            }
        }
    }

    private fun lockAlone(file: File): Closeable? {
        val channel = RandomAccessFile(file, "rw").channel
        val lock: FileLock? = try { channel.tryLock() } catch (e: OverlappingFileLockException) { null }
        if (lock == null) {
            channel.close()
            return null
        }
        return channel // closing it ends the lock
    }

    private fun write(manifest: ModelManifest, bundle: String, models: List<String>): JSONObject {
        val list = JSONArray()
        for (id in models) {
            val model = manifest.models.getValue(id)
            val names = JSONObject()
            for ((name, file) in model.files) names.put(name, manifest.files.getValue(file).sha256)
            list.put(JSONObject().put("id", id).put("name", model.name).put("role", manifest.roleOf(id))
                .put("engine", model.engine).put("backends", JSONArray(model.backends.map { it.name.lowercase() }))
                .put("files", names)
                .put("bytes", model.files.values.map(manifest.files::getValue).distinctBy { it.sha256 }.sumOf { it.size }))
        }
        return JSONObject().put("format", 1).put("version", manifest.version).put("bundle", bundle).put("models", list)
    }

    private fun read(json: JSONObject): InstalledBundle {
        if (json.getInt("format") != 1) throw JSONException("format")
        val models = json.getJSONArray("models")
        return InstalledBundle(json.getInt("version"), json.getString("bundle"), List(models.length()) { index ->
            val model = models.getJSONObject(index)
            val names = model.getJSONObject("files")
            val backends = model.getJSONArray("backends")
            InstalledModel(model.getString("id"), model.getString("name"), model.getString("role"), model.getString("engine"),
                List(backends.length(), backends::getString),
                names.keys().asSequence().toList().associateWith { File(files, names.getString(it)) }, model.getLong("bytes"))
        })
    }

    /** The shared side of a lock file. Java allows one per process, so this process's users share it. */
    private object Shared {
        private class Held(val channel: FileChannel, var users: Int)
        private val held = HashMap<String, Held>()

        fun hold(file: File): Closeable = synchronized(this) {
            val key = file.canonicalPath
            held.getOrPut(key) {
                val channel = RandomAccessFile(file, "rw").channel
                channel.lock(0, Long.MAX_VALUE, true)
                Held(channel, 0)
            }.users++
            Closeable {
                synchronized(this) {
                    val hold = held.getValue(key)
                    if (--hold.users == 0) {
                        hold.channel.close()
                        held.remove(key)
                    }
                }
            }
        }
    }

    companion object {
        private const val USE_LOCK = "use.lock"
        private val CHANGE = Any()
        private var depth = 0 // guarded by CHANGE

        /** Replaces a file in one step: a crash leaves the old contents or the new, never part of them. */
        fun replace(file: File, bytes: ByteArray, written: () -> Unit = {}) {
            file.parentFile?.mkdirs()
            // Two processes may write at once, so each needs its own temporary file.
            val temporary = File.createTempFile(file.name, ".new", file.parentFile)
            FileOutputStream(temporary).use { it.write(bytes); it.fd.sync() }
            written()
            if (!temporary.renameTo(file)) {
                temporary.delete()
                throw IOException("could not replace ${file.name}")
            }
        }
    }
}
