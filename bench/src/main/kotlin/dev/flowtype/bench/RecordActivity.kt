package dev.flowtype.bench

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.util.TypedValue
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import java.io.File
import kotlin.concurrent.thread

/**
 * Records your own test clips, one prompt at a time. Development only: the keyboard itself never
 * stores audio. Files go to the app's private storage; `bench.py pull-recordings` moves them to
 * eval-local/ on your computer and deletes them from the phone. Only the newest batch of prompts is
 * shown: earlier batches are already on the computer.
 */
class RecordActivity : Activity() {
    private data class Prompt(val id: String, val setting: String, val text: String)

    private lateinit var prompts: List<Prompt>
    private var index = 0
    @Volatile private var recording = false
    private var recorder: Thread? = null

    private lateinit var header: TextView
    private lateinit var promptView: TextView
    private lateinit var recordButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val json = JSONArray(assets.open("my_prompts.json").bufferedReader().readText())
        val all = (0 until json.length()).map { json.getJSONObject(it) }
        val newest = all.maxOf { it.optInt("batch", 1) }
        prompts = all.filter { it.optInt("batch", 1) == newest }
            .map { Prompt(it.getString("id"), it.getString("setting"), it.getString("text")) }
        index = prompts.indexOfFirst { !file(it).exists() }.coerceAtLeast(0)

        header = TextView(this)
        promptView = TextView(this).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); setPadding(0, 48, 0, 48) }
        recordButton = Button(this).apply { setOnClickListener { if (recording) stop() else start() } }
        val nav = LinearLayout(this).apply {
            addView(Button(context).apply { text = "Previous"; setOnClickListener { move(-1) } })
            addView(Button(context).apply { text = "Next"; setOnClickListener { move(1) } })
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.mandatorySystemGestures())
                v.setPadding(48 + bars.left, 48 + bars.top, 48 + bars.right, 48 + bars.bottom)
                WindowInsets.CONSUMED
            }
            addView(TextView(context).apply {
                text = "Read each sentence as you would normally dictate it, including any \"um\" or correction it shows. " +
                    "Record the \"noisy\" ones somewhere with background noise and the \"fast\" ones quickly. " +
                    "For \"long\" ones, pause where you'd naturally stop to think. Hold the phone folded or unfolded as each one says."
            })
            addView(header); addView(promptView); addView(recordButton); addView(nav)
        })
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 0)
        }
        render()
    }

    override fun onPause() {
        if (recording) stop()
        super.onPause()
    }

    private fun file(p: Prompt) = File(filesDir, "recordings/${p.id}.wav").also { it.parentFile?.mkdirs() }

    private fun move(step: Int) {
        if (recording) return
        index = (index + step).mod(prompts.size)
        render()
    }

    private fun render() {
        val p = prompts[index]
        val done = prompts.count { file(it).exists() }
        header.text = "${index + 1} of ${prompts.size} · ${p.setting} · ${if (file(p).exists()) "recorded" else "not recorded"} · $done done"
        promptView.text = p.text
        recordButton.text = when {
            recording -> "Stop"
            file(p).exists() -> "Record again"
            else -> "Record"
        }
    }

    @SuppressLint("MissingPermission") // checked in onCreate; a refusal shows as an error below
    private fun start() {
        val target = file(prompts[index])
        recording = true
        render()
        recorder = thread(name = "record") {
            val samples = ShortArray(Wav.SAMPLE_RATE * 60)
            var count = 0
            val record = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Wav.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Wav.SAMPLE_RATE * 2)
            } catch (e: SecurityException) {
                recording = false
                runOnUiThread { header.text = "Microphone permission is needed" }
                return@thread
            }
            record.startRecording()
            while (recording && count < samples.size) {
                val n = record.read(samples, count, minOf(1600, samples.size - count))
                if (n < 0) break
                count += n
            }
            record.release()
            if (count > Wav.SAMPLE_RATE / 2) target.outputStream().use { Wav.write(it, samples, count) }
            runOnUiThread { render() }
        }
    }

    private fun stop() {
        recording = false
        recorder?.join(2_000)
        render()
    }
}
