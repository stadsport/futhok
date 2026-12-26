package dev.flowtype.voice

import android.content.Context
import android.os.Process
import dev.flowtype.models.InstalledModel
import java.io.File

/**
 * Debug builds only: makes self-tests end as files/self-test-forced says, to try the fallbacks on a
 * phone (docs/MODELS.md). One rule per line: `limit 10000`, or `<model>/<backend> works|wrong|crash|hang`.
 */
internal class ForcedOutcomes(context: Context) {
    private val rules = File(context.filesDir, "self-test-forced").takeIf { it.exists() }?.readLines().orEmpty()
        .map { it.trim().split(" ") }.filter { it.size == 2 }.associate { it[0] to it[1] }

    val limitMs: Long? = rules["limit"]?.toLong()

    fun of(model: InstalledModel, backend: String): Boolean? = when (rules["${model.id}/$backend"]) {
        "works" -> true
        "wrong" -> false
        "crash" -> { Process.sendSignal(Process.myPid(), SIGSEGV); Thread.sleep(Long.MAX_VALUE); null }
        "hang" -> { Thread.sleep(Long.MAX_VALUE); null }
        else -> null
    }

    private companion object {
        const val SIGSEGV = 11
    }
}
