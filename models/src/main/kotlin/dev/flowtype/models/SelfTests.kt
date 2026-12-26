package dev.flowtype.models

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The self-tests of the installed bundle, kept in one file beside it. */
internal class SelfTests(private val installation: Installation, private val file: File, private val system: String) {
    var record: TestRecord
        get() = TestRecord.read(if (file.exists()) file.readText() else null, system)
        private set(value) = Installation.replace(file, value.json().toString().toByteArray())

    private fun change(change: (TestRecord) -> TestRecord) = installation.changing { record = change(record) }

    /** Forgets every result, to test again. */
    fun reset() = change { TestRecord(system) }

    /** Whether something installed has not been tested on this system. */
    fun needed(): Boolean = installation.current()?.let { record.next(it.models) } != null

    /** Settles an attempt that a process left behind; call it before [run]. */
    fun recover(crashed: (pid: Int) -> Boolean) = change { it.recover(crashed) }

    /**
     * Tests until every installed model works somewhere or has failed everywhere. [attempt] says
     * whether the result was right. One that takes longer than [limitMs] cannot be stopped from
     * inside, so it is written down as hung and [die] must end the process.
     */
    fun run(pid: Int, limitMs: Long, die: () -> Unit, attempt: (InstalledModel, String) -> Boolean) {
        while (true) {
            val lease = installation.lease() ?: return
            lease.use {
                val next = record.next(lease.bundle.models) ?: return
                change { it.begin(next, pid) }
                val done = CountDownLatch(1)
                thread(isDaemon = true, name = "self-test-limit") {
                    if (!done.await(limitMs, TimeUnit.MILLISECONDS)) {
                        change { it.end(next, Outcome.HUNG) }
                        die()
                    }
                }
                val outcome = try {
                    if (attempt(next.model, next.backend)) Outcome.WORKS else Outcome.WRONG
                } catch (e: Throwable) {
                    Outcome.ERROR // also an OutOfMemoryError or a missing native library
                }
                done.countDown()
                change { it.end(next, outcome) }
            }
        }
    }

    /**
     * The models to have instead, when an installed one failed everywhere and the list has another
     * for the same role that has not failed. Null when there is nothing to replace, or when the
     * list is not the installed one: then the user is offered the update instead.
     */
    fun replacement(manifest: ModelManifest): List<String>? {
        val installed = installation.current() ?: return null
        val bundle = manifest.bundles[installed.bundle] ?: return null
        if (manifest.version != installed.version && !manifest.matches(installed, installed.bundle)) return null
        val record = record
        val ids = installed.models.map { it.id }.toMutableList()
        for (model in installed.models.filter(record::failed)) {
            val other = (bundle.models + bundle.fallbacks).firstOrNull { id ->
                val candidate = manifest.models.getValue(id)
                val hashes = candidate.files.values.map { manifest.files.getValue(it).sha256 }
                id !in ids && candidate.role.name.lowercase() == model.role &&
                    candidate.backends.any { record.results[TestRecord.key(id, hashes, it.name.lowercase())] in listOf(null, Outcome.WORKS) }
            } ?: continue
            ids[ids.indexOf(model.id)] = other
        }
        return ids.takeIf { it != installed.models.map(InstalledModel::id) }
    }
}
