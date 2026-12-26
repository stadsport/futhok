package dev.flowtype.models

import java.io.File
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What the user asked for. Kept until it is done or cancelled, so it survives a restart. */
internal data class DownloadRequest(
    val bundle: String,
    val mobileData: Boolean,
    val paused: Boolean,
    /** Instead of the bundle's own models, when one of those failed its self-test. */
    val replacement: Replacement? = null,
    /** The languages to have besides the bundle, so that an update keeps them; with [replacement], the one being added. */
    val languages: List<String> = emptyList(),
) {
    /** Only for the installed [version], so that it cannot bring an update along. */
    data class Replacement(val version: Int, val models: List<String>)

    /** The language that is being added to what is installed. */
    val adding: String? get() = if (replacement != null) languages.singleOrNull() else null

    /** Whether it still makes sense with this list; a replacement for an older version does not. */
    fun current(manifest: ModelManifest?): Boolean = manifest != null && models(manifest) != null

    /** The models to have, or null if the list does not have them. */
    fun models(manifest: ModelManifest): List<String>? = when {
        replacement == null -> manifest.bundles[bundle]?.models?.plus(languages.mapNotNull { manifest.languages[it]?.model })
        manifest.version != replacement.version -> null
        else -> replacement.models.takeIf(manifest.models.keys::containsAll)
    }
}

/** How far a download is. The numbers are bytes. */
data class DownloadStatus(val state: State, val done: Long = 0, val total: Long = 0, val problem: Problem? = null) {
    enum class State {
        /** Nothing asked for. */
        IDLE,
        /** Asked for, but not running: it waits for Wi-Fi, or for another try after [problem]. */
        WAITING,
        DOWNLOADING,
        PAUSED,
        /** Stopped by [problem]. It goes on only when asked again. */
        FAILED,
        /** Every file arrived, was checked and is installed. */
        DONE,
    }
}

/** How the last look for a newer list ended. */
enum class UpdateCheck { NEVER, RUNNING, DONE, NEEDS_NEWER_APP, FAILED }

/**
 * The request and status, as small files that the settings and the ":models" process share.
 * Each write replaces the whole file, so a reader never sees half of one.
 */
internal class DownloadState(private val folder: File) {
    private val requestFile = File(folder, "request.json")
    private val statusFile = File(folder, "status.json")
    private val checkFile = File(folder, "check.json")

    var request: DownloadRequest?
        get() = read(requestFile) {
            DownloadRequest(it.getString("bundle"), it.getBoolean("mobileData"), it.getBoolean("paused"),
                it.optJSONArray("models")?.let { ids ->
                    DownloadRequest.Replacement(it.getInt("version"), List(ids.length(), ids::getString))
                },
                it.optJSONArray("languages")?.let { tags -> List(tags.length(), tags::getString) }.orEmpty())
        }
        set(value) = write(requestFile, value?.let {
            JSONObject().put("bundle", it.bundle).put("mobileData", it.mobileData).put("paused", it.paused)
                .put("version", it.replacement?.version).put("models", it.replacement?.let { r -> JSONArray(r.models) })
                .put("languages", JSONArray(it.languages))
        })

    var status: DownloadStatus
        get() = read(statusFile) { json ->
            DownloadStatus(
                DownloadStatus.State.valueOf(json.getString("state")), json.getLong("done"), json.getLong("total"),
                json.optString("problem").ifEmpty { null }?.let(Problem::valueOf),
            )
        } ?: DownloadStatus(DownloadStatus.State.IDLE)
        set(value) = write(statusFile, JSONObject().put("state", value.state.name).put("done", value.done)
            .put("total", value.total).put("problem", value.problem?.name.orEmpty()))

    var check: UpdateCheck
        get() = read(checkFile) { UpdateCheck.valueOf(it.getString("check")) } ?: UpdateCheck.NEVER
        set(value) = write(checkFile, JSONObject().put("check", value.name))

    /** Milliseconds since the status was last written. */
    fun silentFor(): Long = System.currentTimeMillis() - statusFile.lastModified()

    /** A damaged file counts as missing. */
    private fun <T> read(file: File, parse: (JSONObject) -> T): T? = try {
        if (file.exists()) parse(JSONObject(file.readText())) else null
    } catch (e: JSONException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: java.io.IOException) {
        null
    }

    private fun write(file: File, json: JSONObject?) {
        if (json == null) {
            file.delete()
            return
        }
        Installation.replace(file, json.toString().toByteArray())
    }
}
