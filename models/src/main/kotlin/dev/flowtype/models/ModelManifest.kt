package dev.flowtype.models

import java.net.URI
import java.net.URISyntaxException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A manifest that is damaged or breaks a rule. The message never holds more than ids and rules. */
internal class BadManifest(message: String) : Exception(message)

/**
 * The list of model files FlowType may download and use (docs/MODELS.md). Only make one with
 * [SignedManifest], which checks the signature first.
 */
internal data class ModelManifest(
    /** Higher is newer. An older manifest never replaces a newer one. */
    val version: Int,
    /** The smallest app version code that can use this manifest. */
    val minAppVersion: Int,
    val files: Map<String, ModelFile>,
    val models: Map<String, Model>,
    val bundles: Map<String, Bundle>,
    /** Speech models for one more language each, by its tag, such as "zh". The user adds them to a Standard bundle. */
    val languages: Map<String, Language> = emptyMap(),
) {
    /**
     * The bundle for a chip, such as "sm8750" or "sm8750-lite", if the list has one; else the one
     * for every phone. Null if the list has none of this size.
     */
    fun bundleFor(chip: String, size: VoiceSize = VoiceSize.STANDARD): String? = when (size) {
        VoiceSize.STANDARD -> listOf(chip.lowercase(), DEFAULT_BUNDLE)
        VoiceSize.LITE -> listOf("${chip.lowercase()}-$LITE_BUNDLE", LITE_BUNDLE)
    }.firstOrNull(bundles::containsKey)

    /** The files of a bundle's own models and of these [languages], each once. */
    fun filesOf(bundle: String, languages: List<String> = emptyList()): List<ModelFile> =
        filesOf(bundles.getValue(bundle).models + languages.mapNotNull { this.languages[it]?.model })

    fun filesOf(models: List<String>): List<ModelFile> = models
        .flatMap { this.models.getValue(it).files.values }.map(files::getValue).distinctBy { it.sha256 }

    /**
     * What an installed model is for: "speech", "cleanup", or "speech:zh" for one that is only for that
     * language. So whoever looks for "speech" never gets one that was added for another language.
     */
    fun roleOf(model: String): String = languages.entries.firstOrNull { it.value.model == model }?.let { InstalledModel.speechFor(it.key) }
        ?: models.getValue(model).role.name.lowercase()

    /** Whether [installed] is exactly this bundle and the languages added to it, file by file, whatever version it came with. */
    fun matches(installed: InstalledBundle, bundle: String): Boolean {
        val wanted = bundles[bundle]?.models?.plus(installed.languages.map { languages[it]?.model ?: return false }) ?: return false
        return installed.models.map { it.id }.toSet() == wanted.toSet() && installed.models.all { model ->
            model.files.mapValues { it.value.name } == models.getValue(model.id).files.mapValues { files.getValue(it.value).sha256 }
        }
    }

    data class ModelFile(val url: String, val size: Long, val sha256: String)

    enum class Role { SPEECH, CLEANUP }

    enum class Backend { CPU, GPU, NPU }

    data class Model(
        val name: String,
        val role: Role,
        /** Which of the app's engines runs it. */
        val engine: String,
        /** In the order to try them. */
        val backends: List<Backend>,
        /** File names as the engine expects them, to ids in [ModelManifest.files]. */
        val files: Map<String, String>,
        val licence: String,
        val attribution: String,
    )

    data class Bundle(
        /** Downloaded at setup. */
        val models: List<String>,
        /** Downloaded only when a model of the same role fails its self-test. */
        val fallbacks: List<String>,
        val minRamMb: Int,
    )

    data class Language(val model: String, val minRamMb: Int)

    companion object {
        const val FORMAT = 1
        const val DEFAULT_BUNDLE = "default"
        const val LITE_BUNDLE = "lite"
        const val MAX_BYTES = 256 * 1024
        private const val MAX_FILE_SIZE = 16L * 1024 * 1024 * 1024
        private val ID = Regex("[a-z0-9][a-z0-9.-]{0,63}")
        private val LANGUAGE = Regex("[a-z]{2,3}")
        private val FILE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
        private val SHA256 = Regex("[0-9a-f]{64}")

        fun parse(bytes: ByteArray): ModelManifest {
            if (bytes.size > MAX_BYTES) throw BadManifest("too large")
            return try {
                parse(JSONObject(bytes.toString(Charsets.UTF_8)))
            } catch (e: JSONException) {
                throw BadManifest("not a valid manifest: missing or wrong field")
            }
        }

        private fun parse(json: JSONObject): ModelManifest {
            if (int(json, "format") != FORMAT) throw BadManifest("unknown format")
            val files = entries(json, "files") { id, it ->
                ModelFile(
                    url = https(id, string(it, "url")),
                    size = long(it, "size").also { size ->
                        if (size !in 1..MAX_FILE_SIZE) throw BadManifest("$id: size out of range")
                    },
                    sha256 = string(it, "sha256").also { hash ->
                        if (!SHA256.matches(hash)) throw BadManifest("$id: not a SHA-256 hash")
                    },
                )
            }
            val models = entries(json, "models") { id, it ->
                val names = it.getJSONObject("files")
                Model(
                    name = string(it, "name"),
                    role = named(id, string(it, "role"), Role.entries),
                    engine = string(it, "engine"),
                    backends = strings(it.getJSONArray("backends")).map { b -> named(id, b, Backend.entries) },
                    files = names.keys().asSequence().toList().associateWith { name ->
                        if (!FILE_NAME.matches(name)) throw BadManifest("$id: unsafe file name")
                        string(names, name).also { file ->
                            if (file !in files) throw BadManifest("$id: unknown file")
                        }
                    },
                    licence = string(it, "licence"),
                    attribution = string(it, "attribution"),
                ).also { model ->
                    if (model.backends.isEmpty() || model.files.isEmpty()) throw BadManifest("$id: no backends or files")
                }
            }
            val bundles = entries(json, "bundles") { id, it ->
                Bundle(
                    models = strings(it.getJSONArray("models")),
                    fallbacks = strings(it.getJSONArray("fallbacks")),
                    minRamMb = int(it, "minRamMb"),
                ).also { bundle ->
                    if (bundle.models.isEmpty()) throw BadManifest("$id: no models")
                    if ((bundle.models + bundle.fallbacks).any { m -> m !in models }) throw BadManifest("$id: unknown model")
                }
            }
            if (bundles.isEmpty()) throw BadManifest("no bundles")
            // Lists had none before version 3, and apps from before then ignore them.
            val languages = if (!json.has("languages")) emptyMap() else entries(json, "languages") { tag, it ->
                Language(string(it, "model"), int(it, "minRamMb")).also { language ->
                    if (!LANGUAGE.matches(tag)) throw BadManifest("$tag: not a language")
                    if (models[language.model]?.role != Role.SPEECH) throw BadManifest("$tag: no speech model")
                    if (bundles.values.any { b -> language.model in b.models + b.fallbacks }) throw BadManifest("$tag: its model is in a bundle")
                }
            }
            if (languages.values.map { it.model }.toSet().size < languages.size) throw BadManifest("two languages share a model")
            return ModelManifest(
                version = int(json, "version").also { if (it < 1) throw BadManifest("version must be 1 or more") },
                minAppVersion = int(json, "minAppVersion"),
                files = files, models = models, bundles = bundles, languages = languages,
            )
        }

        private fun <T> entries(json: JSONObject, name: String, read: (String, JSONObject) -> T): Map<String, T> {
            val group = json.getJSONObject(name)
            return group.keys().asSequence().toList().associateWith { id ->
                if (!ID.matches(id)) throw BadManifest("$name: unsafe id")
                read(id, group.getJSONObject(id))
            }
        }

        // org.json turns "5" into 5 and 5 into "5"; a manifest must have the right type.
        private fun string(json: JSONObject, name: String): String =
            json.get(name) as? String ?: throw BadManifest("$name must be text")

        private fun long(json: JSONObject, name: String): Long = when (val value = json.get(name)) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw BadManifest("$name must be a whole number")
        }

        private fun int(json: JSONObject, name: String): Int = long(json, name).let {
            if (it !in 0..Int.MAX_VALUE) throw BadManifest("$name out of range")
            it.toInt()
        }

        private fun strings(array: JSONArray): List<String> =
            List(array.length()) { array.get(it) as? String ?: throw BadManifest("list entries must be text") }

        private fun <E : Enum<E>> named(id: String, value: String, all: List<E>): E =
            all.firstOrNull { it.name.lowercase() == value } ?: throw BadManifest("$id: unknown role or backend")

        private fun https(id: String, url: String): String {
            val uri = try { URI(url) } catch (e: URISyntaxException) { throw BadManifest("$id: bad address") }
            if (uri.scheme != "https" || uri.host.isNullOrEmpty() || uri.userInfo != null || uri.fragment != null) {
                throw BadManifest("$id: the address must be plain https")
            }
            return url
        }
    }
}
