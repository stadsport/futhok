package dev.flowtype.bench

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import dev.flowtype.voice.PiecewiseCleanup
import dev.flowtype.voice.CleanupHints
import dev.flowtype.voice.CleanupPrompt
import dev.flowtype.voice.SessionReplay
import dev.flowtype.voice.SpeechTrim
import dev.flowtype.voice.Transcript
import dev.flowtype.voice.Vocabulary
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/**
 * Runs one benchmark job and writes its results, then stays open showing a summary.
 *
 * Job: files/jobs/<run>.json. Results: files/runs/<run>/{outputs.jsonl,summary.json,done}, in the
 * app's private storage. The runner copies files in and out with `run-as`, which debug builds allow.
 * The runner force-stops the app before each job, so memory peaks belong to that job alone.
 */
class BenchActivity : Activity() {
    private lateinit var log: TextView


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        log = TextView(this).apply { setPadding(32, 96, 32, 32); setTextIsSelectable(true) }
        setContentView(ScrollView(this).apply { addView(log) })
        start(intent)
    }

    // singleTask: a launch that reaches an activity that is already open arrives here instead.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start(intent)
    }

    private fun start(intent: Intent) {
        val run = intent.getStringExtra("run") ?: return show("Start this from tools/bench/bench.py")
        if (running) return show("Busy; ignoring $run")
        running = true
        thread(name = "bench") { execute(run) }
    }

    override fun onPause() {
        super.onPause()
        if (running) pausedAt = SystemClock.elapsedRealtime()
    }

    override fun onResume() {
        super.onResume()
        if (pausedAt != 0L) pausedMs += SystemClock.elapsedRealtime() - pausedAt
        pausedAt = 0L
    }

    private fun execute(run: String) {
        val root = filesDir
        val out = File(root, "runs/$run").apply { deleteRecursively(); mkdirs() }
        val summary = JSONObject().put("run", run).put("device", DeviceStats.device())
        try {
            val job = JSONObject(File(root, "jobs/$run.json").readText())
            summary.put("job", job).put("thermalBefore", DeviceStats.thermal(this))
            val model = job.optString("model").takeIf { it.isNotEmpty() }?.let { File(root, it).path }
            val backend = job.getString("backend")
            val opts = job.optJSONObject("options")?.let { o -> o.keys().asSequence().associateWith { o.getString(it) } } ?: emptyMap()
            val items = job.getJSONArray("items")
            val results = File(out, "outputs.jsonl").bufferedWriter()
            when (job.getString("suite")) {
                "stt" -> runStt(job.getString("engine"), model, backend, opts, items, root, results, summary)
                "cleanup" -> runCleanup(job.getString("engine"), model, backend, opts, job.getString("systemPrompt"), items, results, summary)
                "translate" -> runTranslate(job.getString("engine"), model, backend, opts, items, results, summary)
                "dictation" -> runDictation(job, model, backend, opts, items, root, results, summary)
                else -> error("unknown suite")
            }
            results.close()
            summary.put("thermalAfter", DeviceStats.thermal(this))
            summary.put("peakRssMb", DeviceStats.peakRssMb()).put("graphicsMb", DeviceStats.graphicsMb())
            summary.put("pausedMs", pausedMs + if (pausedAt != 0L) SystemClock.elapsedRealtime() - pausedAt else 0L).put("ok", true)
        } catch (e: Throwable) {
            Log.e(TAG, "run failed", e)
            summary.put("ok", false).put("error", e.toString())
        }
        running = false
        File(out, "summary.json").writeText(summary.toString(2))
        File(out, "done").writeText("")
        show("Run $run finished: ${if (summary.optBoolean("ok")) "ok" else summary.optString("error")}")
    }

    private fun runStt(id: String, model: String?, backend: String, opts: Map<String, String>, items: JSONArray, root: File, results: java.io.Writer, summary: JSONObject) {
        val warmup = Wav.read(File(root, items.getJSONObject(0).getString("audio")))
        // vad=trim: transcribe only the speech the app would keep (docs/VAD.md).
        val vad = when (opts["vad"]) {
            null, "off" -> null
            "trim" -> Engines.vad(this)
            else -> error("unknown vad option")
        }
        // stream=realtime: play each clip through a dictation session as if spoken (docs/BENCHMARKS.md).
        val stream = when (opts["stream"]) {
            null, "off" -> false
            "realtime" -> true
            else -> error("unknown stream option")
        }
        val tailMs = opts["tail"]?.toLong() ?: 0L
        // windows=dump: also write each window's tokens and times, to study how windows are joined.
        val dump = opts["windows"] == "dump"
        val replayVad = if (stream) SpeechTrim.load(this) else null
        val loadStart = SystemClock.elapsedRealtime()
        Engines.speech(id, this, model, backend, opts - "vad" - "stream" - "tail" - "windows").use { engine ->
            summary.put("loadMs", SystemClock.elapsedRealtime() - loadStart)
                .put("backendUsed", engine.runsOn).put("notes", engine.notes)
                .put("rssAfterLoadMb", DeviceStats.currentRssMb())
            val warmStart = SystemClock.elapsedRealtime()
            engine.transcribe(warmup) // the first call often includes one-time setup
            summary.put("warmupMs", SystemClock.elapsedRealtime() - warmStart)
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val audio = Wav.read(File(root, item.getString("audio")))
                if (replayVad != null) {
                    val r = SessionReplay.run(engine, replayVad, audio, tailMs)
                    results.write(JSONObject().put("id", item.getString("id")).put("text", r.text)
                        .put("ms", audio.size * 1000L / Wav.SAMPLE_RATE + tailMs + r.afterStopMs).put("audioMs", audio.size * 1000L / Wav.SAMPLE_RATE)
                        .put("streamed", true).put("firstPartialMs", r.firstPartialMs ?: JSONObject.NULL).put("finalMs", r.finalMs)
                        .put("afterStopMs", r.afterStopMs).put("partials", r.partials).put("keptMs", r.keptMs).toString() + "\n")
                    show("${i + 1}/${items.length()}")
                    continue
                }
                val start = SystemClock.elapsedRealtime()
                val heard = vad?.let { it(audio) } ?: audio
                val vadMs = SystemClock.elapsedRealtime() - start
                val t = if (heard.isEmpty()) Transcript("") else engine.transcribe(heard)
                val ms = SystemClock.elapsedRealtime() - start
                results.write(JSONObject().put("id", item.getString("id")).put("text", t.text)
                    .put("ms", ms).put("audioMs", audio.size * 1000L / Wav.SAMPLE_RATE)
                    .put("firstPartialMs", t.firstPartialMs ?: JSONObject.NULL).put("finalMs", t.finalMs ?: JSONObject.NULL).put("retriedWindows", t.retriedWindows)
                    .put("vadMs", vadMs).put("keptMs", heard.size * 1000L / Wav.SAMPLE_RATE)
                    .apply { if (dump) put("windows", org.json.JSONArray(t.windows.map { (s, w) -> org.json.JSONArray(listOf(s, org.json.JSONArray(w.map { org.json.JSONArray(listOf(it.first, it.second)) }))) })) }
                    .toString() + "\n")
                show("${i + 1}/${items.length()}")
            }
        }
    }

    private fun runCleanup(id: String, model: String?, backend: String, opts: Map<String, String>, prompt: String, items: JSONArray, results: java.io.Writer, summary: JSONObject) {
        val loadStart = SystemClock.elapsedRealtime()
        Engines.cleanup(id, this, model, backend, opts).use { engine ->
            summary.put("loadMs", SystemClock.elapsedRealtime() - loadStart)
                .put("backendUsed", engine.runsOn).put("notes", engine.notes)
                .put("rssAfterLoadMb", DeviceStats.currentRssMb())
            val warmStart = SystemClock.elapsedRealtime()
            val prompts = CleanupPrompt(prompt)
            val common = Vocabulary.commonWords(this)
            engine.clean(prompts.text(), items.getJSONObject(0).getString("raw"))
            summary.put("warmupMs", SystemClock.elapsedRealtime() - warmStart)
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val words = item.optJSONArray("vocabulary")
                // As in a dictation: the surely misheard terms are fixed first, the model is asked about the rest.
                val vocabulary = Vocabulary((0 until (words?.length() ?: 0)).map { words!!.getString(it) }, common)
                val raw = vocabulary.fix(item.getString("raw"))
                if (opts["pieces"] == "on") {
                    val r = PiecewiseCleanup(engine, prompts).run(raw, vocabulary, item.optString("field") == "single-line", item.optBoolean("correction"), whole = false)
                    results.write(JSONObject().put("id", item.getString("id")).put("text", r.model).put("raw", raw).put("kept", r.refused.isEmpty()).put("shown", r.text)
                        .put("refused", r.refused.joinToString("+")).put("ms", r.lastMs)
                        .put("allMs", r.allMs).put("pieces", r.pieces).put("outcome", r.outcome).toString() + "\n")
                    show("${i + 1}/${items.length()}")
                    continue
                }
                val preparing = SystemClock.elapsedRealtime()
                engine.prepare(prompts.text())
                val prepareMs = SystemClock.elapsedRealtime() - preparing
                // As in use, where the user is talking: without a rest a phone slows its GPU down after some 15 s.
                Thread.sleep(opts["restMs"]?.toLong() ?: 0)
                val hints = CleanupHints(vocabulary.maybe(raw), item.optString("field") == "single-line", item.optBoolean("correction"))
                val start = SystemClock.elapsedRealtime()
                val g = engine.clean(prompts.text(hints), raw)
                val ms = SystemClock.elapsedRealtime() - start
                results.write(JSONObject().put("id", item.getString("id")).put("text", hints.fit(g.text)).put("raw", raw).put("kept", hints.keeps(raw, hints.fit(g.text))).put("ms", ms)
                    .put("prepareMs", prepareMs).put("outputTokens", g.outputTokens)
                    .put("firstTokenMs", g.firstTokenMs ?: JSONObject.NULL).toString() + "\n")
                show("${i + 1}/${items.length()}")
            }
        }
    }

    /** Each item's `prompt` is the whole message: translation models take no system instructions. */
    private fun runTranslate(id: String, model: String?, backend: String, opts: Map<String, String>, items: JSONArray, results: java.io.Writer, summary: JSONObject) {
        val loadStart = SystemClock.elapsedRealtime()
        Engines.cleanup(id, this, model, backend, opts).use { engine ->
            summary.put("loadMs", SystemClock.elapsedRealtime() - loadStart)
                .put("backendUsed", engine.runsOn).put("notes", engine.notes)
            val warmStart = SystemClock.elapsedRealtime()
            engine.reply("", items.getJSONObject(0).getString("prompt"))
            summary.put("warmupMs", SystemClock.elapsedRealtime() - warmStart)
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                // As in use, where the user is typing in between.
                Thread.sleep(opts["restMs"]?.toLong() ?: 0)
                val start = SystemClock.elapsedRealtime()
                val g = engine.reply("", item.getString("prompt"))
                results.write(JSONObject().put("id", item.getString("id")).put("text", g.text).put("ms", SystemClock.elapsedRealtime() - start)
                    .put("outputTokens", g.outputTokens).put("firstTokenMs", g.firstTokenMs ?: JSONObject.NULL).toString() + "\n")
                show("${i + 1}/${items.length()}")
            }
        }
    }

    /**
     * A paced dictation session: both models stay loaded; each utterance takes its audio length of
     * wall time, as if spoken, then a pause. Speech-to-text runs on the whole utterance after it "ends",
     * so the latency counted is Parakeet's last-window time (the part a streaming engine cannot hide)
     * plus cleanup. Only numbers are written, never text.
     */
    private fun runDictation(job: JSONObject, model: String?, backend: String, opts: Map<String, String>, items: JSONArray, root: File, results: java.io.Writer, summary: JSONObject) {
        val cleanupModel = File(root, job.getString("cleanupModel")).path
        val cleanupBackend = job.getString("cleanupBackend")
        val prompt = CleanupPrompt(job.getString("systemPrompt")).text()
        val pauseMs = job.optLong("pauseMs", 1500)
        val gapSamples = Wav.SAMPLE_RATE * 3 / 10 // 300 ms between clips joined into one utterance
        fun utterance(item: JSONObject): FloatArray {
            val parts = item.getJSONArray("audio").let { a -> (0 until a.length()).map { Wav.read(File(root, a.getString(it))) } }
            val out = FloatArray(parts.sumOf { it.size } + gapSamples * (parts.size - 1))
            var at = 0
            parts.forEachIndexed { i, p -> p.copyInto(out, at); at += p.size + if (i < parts.size - 1) gapSamples else 0 }
            return out
        }
        val battery = getSystemService(android.os.BatteryManager::class.java)
        fun chargeUah() = battery.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        fun memAvailableMb() = File("/proc/meminfo").readLines().first { it.startsWith("MemAvailable:") }
            .split(Regex("\\s+"))[1].toLong() / 1024.0
        var t = SystemClock.elapsedRealtime()
        Engines.speech(job.getString("engine"), this, model, backend, opts).use { stt ->
            summary.put("sttLoadMs", SystemClock.elapsedRealtime() - t).put("sttNotes", stt.notes)
            t = SystemClock.elapsedRealtime()
            Engines.cleanup(job.getString("cleanupEngine"), this, cleanupModel, cleanupBackend, opts).use { cleanup ->
                summary.put("cleanupLoadMs", SystemClock.elapsedRealtime() - t).put("cleanupNotes", cleanup.notes)
                    .put("backendUsed", "${stt.runsOn} + ${cleanup.runsOn}")
                    .put("notes", "${stt.notes} | ${cleanup.notes}")
                val first = utterance(items.getJSONObject(0))
                t = SystemClock.elapsedRealtime()
                cleanup.clean(prompt, stt.transcribe(first).text)
                summary.put("warmupMs", SystemClock.elapsedRealtime() - t).put("rssAfterLoadMb", DeviceStats.currentRssMb())
                summary.put("chargeStartUah", chargeUah()).put("memAvailableStartMb", memAvailableMb())
                val sessionStart = SystemClock.elapsedRealtime()
                var minMemAvailable = Double.MAX_VALUE
                var overlapMs = 0L // processing that ran past the pause into the next utterance
                for (i in 0 until items.length()) {
                    val item = items.getJSONObject(i)
                    val audio = utterance(item)
                    val audioMs = audio.size * 1000L / Wav.SAMPLE_RATE
                    Thread.sleep(maxOf(0L, audioMs - overlapMs)) // the user is speaking
                    val start = SystemClock.elapsedRealtime()
                    val tr = stt.transcribe(audio)
                    val sttMs = SystemClock.elapsedRealtime() - start
                    val g = cleanup.clean(prompt, tr.text)
                    val cleanMs = SystemClock.elapsedRealtime() - start - sttMs
                    val finalMs = tr.finalMs ?: sttMs
                    val memAvail = memAvailableMb().also { minMemAvailable = minOf(minMemAvailable, it) }
                    val th = DeviceStats.thermal(this)
                    results.write(JSONObject().put("id", "u${i + 1}").put("atS", (start - sessionStart) / 1000.0)
                        .put("audioMs", audioMs).put("words", item.getInt("words"))
                        .put("sttMs", sttMs).put("firstPartialMs", tr.firstPartialMs ?: JSONObject.NULL).put("finalMs", finalMs)
                        .put("cleanMs", cleanMs).put("firstTokenMs", g.firstTokenMs ?: JSONObject.NULL).put("outputTokens", g.outputTokens)
                        .put("latencyMs", finalMs + cleanMs).put("busyMs", sttMs + cleanMs).put("overlapBeforeMs", overlapMs)
                        .put("rssMb", DeviceStats.currentRssMb()).put("memAvailableMb", memAvail)
                        .put("thermal", th.getInt("status")).put("headroom", th.getDouble("headroom10s")).put("batteryC", th.getDouble("batteryC"))
                        .put("chargeUah", chargeUah()).toString() + "\n")
                    results.flush()
                    show("${i + 1}/${items.length()}")
                    // A pause before the next utterance; work beyond it overlaps that utterance's speech.
                    val busy = SystemClock.elapsedRealtime() - start
                    if (busy < pauseMs) Thread.sleep(pauseMs - busy)
                    overlapMs = maxOf(0L, busy - pauseMs)
                }
                summary.put("sessionS", (SystemClock.elapsedRealtime() - sessionStart) / 1000.0)
                    .put("chargeEndUah", chargeUah()).put("memAvailableMinMb", minMemAvailable)
            }
        }
    }

    private fun show(text: String) = runOnUiThread { log.text = text }

    private companion object {
        // The process's, not the activity's: folding the phone makes a new activity from the same
        // launch, which must not start the run a second time over the first one's results.
        @Volatile var pausedMs = 0L
        @Volatile var pausedAt = 0L
        @Volatile var running = false
        const val TAG = "FlowBench"
    }
}
