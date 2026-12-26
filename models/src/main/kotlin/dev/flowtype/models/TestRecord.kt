package dev.flowtype.models

import org.json.JSONException
import org.json.JSONObject

/** How a model did on one backend. Everything but [WORKS] rules the backend out. */
enum class Outcome {
    WORKS,
    /** It ran, but the result was not what it should be. */
    WRONG,
    /** It could not be loaded or run. */
    ERROR,
    /** Its process crashed. */
    CRASHED,
    /** It did not finish in time. */
    HUNG,
    /** Its process kept being stopped by something else, such as a lack of memory. */
    INTERRUPTED,
}

/** One model on one backend. */
data class Attempt(val model: InstalledModel, val backend: String)

/**
 * What the self-tests found, and the rules that follow from it. An attempt is written down before
 * it starts, so one that takes its process with it still counts and cannot repeat forever.
 *
 * Results hold for one [system]: an Android or app update empties them. A model is known by its
 * files, so new files are tested and unchanged ones are not tested again.
 */
internal data class TestRecord(
    val system: String,
    val results: Map<String, Outcome> = emptyMap(),
    val running: Running? = null,
) {
    /** The attempt that is under way, or was when its process ended. */
    data class Running(val key: String, val pid: Int, val tries: Int)

    /** The next thing to test: each model's backends in order, up to the first that works. */
    fun next(models: List<InstalledModel>): Attempt? = models.firstNotNullOfOrNull { model ->
        if (working(model) != null) null
        else model.backends.firstOrNull { key(model, it) !in results }?.let { Attempt(model, it) }
    }

    /** The backend to run this model on, or null when none is known to work. */
    fun working(model: InstalledModel): String? = model.backends.firstOrNull { results[key(model, it)] == Outcome.WORKS }

    /** The first model of a role that is known to work, and where. */
    fun working(bundle: InstalledBundle, role: String): Working? =
        bundle.models.filter { it.role == role }.firstNotNullOfOrNull { model -> working(model)?.let { Working(model, it) } }

    fun failed(model: InstalledModel): Boolean = working(model) == null && next(listOf(model)) == null

    fun begin(attempt: Attempt, pid: Int): TestRecord {
        val key = key(attempt.model, attempt.backend)
        return copy(running = Running(key, pid, tries = if (running?.key == key) running.tries + 1 else 1))
    }

    fun end(attempt: Attempt, outcome: Outcome): TestRecord =
        copy(results = results + (key(attempt.model, attempt.backend) to outcome), running = null)

    /**
     * Settles an attempt whose process ended. A crash rules the backend out at once. Another end,
     * such as Android needing the memory or the phone restarting, may be chance: it gets
     * [MAX_TRIES] tries.
     */
    fun recover(crashed: (pid: Int) -> Boolean): TestRecord {
        val left = running ?: return this
        val outcome = when {
            crashed(left.pid) -> Outcome.CRASHED
            left.tries >= MAX_TRIES -> Outcome.INTERRUPTED
            else -> return this
        }
        return copy(results = results + (left.key to outcome), running = null)
    }

    fun json(): JSONObject = JSONObject().put("system", system)
        .put("results", JSONObject().also { for ((key, outcome) in results) it.put(key, outcome.name) })
        .also { json -> running?.let { json.put("running", JSONObject().put("key", it.key).put("pid", it.pid).put("tries", it.tries)) } }

    companion object {
        const val MAX_TRIES = 3

        fun key(id: String, hashes: Collection<String>, backend: String) =
            hashes.map { it.take(16) }.sorted().joinToString("+", "$id:", "/$backend")

        private fun key(model: InstalledModel, backend: String) = key(model.id, model.files.values.map { it.name }, backend)

        /** Results from another [system], or a damaged file, count for nothing. */
        fun read(text: String?, system: String): TestRecord = try {
            val json = JSONObject(text.orEmpty())
            if (json.getString("system") != system) throw JSONException("another system")
            val results = json.getJSONObject("results")
            TestRecord(
                system,
                results.keys().asSequence().toList().associateWith { Outcome.valueOf(results.getString(it)) },
                json.optJSONObject("running")?.let { Running(it.getString("key"), it.getInt("pid"), it.getInt("tries")) },
            )
        } catch (e: JSONException) {
            TestRecord(system)
        } catch (e: IllegalArgumentException) {
            TestRecord(system)
        }
    }
}
