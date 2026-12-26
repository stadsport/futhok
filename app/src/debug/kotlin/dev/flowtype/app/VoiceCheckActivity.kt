package dev.flowtype.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import dev.flowtype.models.VoiceModels
import dev.flowtype.voice.Backend
import dev.flowtype.voice.CleanupPrompt
import dev.flowtype.voice.VoiceEngines
import dev.flowtype.voice.VoiceProcess
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * Debug builds only, opened over adb: runs the installed models once, in the ":voice" process
 * (docs/MODELS.md). It transcribes files/voice-check/clip.pcm (16 kHz mono, 16-bit), if there is
 * one, and cleans a fixed sentence. The results are only shown, never written or logged.
 */
class VoiceCheckActivity : Activity() {
    private lateinit var view: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = TextView(this).apply { textSize = 16f; setPadding(32, 32, 32, 32) }
        setContentView(ScrollView(this).apply { addView(view) })
        VoiceProcess.require()
        show("process ${Application.getProcessName()}")
        thread(name = "voice-check") {
            try {
                check()
                show("finished")
            } catch (e: Throwable) {
                show("failed: $e")
            }
        }
    }

    private fun check() = VoiceModels.open(this).use { lease ->
        val models = (lease ?: return@use show("no models installed")).bundle.models
        val clip = File(filesDir, "voice-check/clip.pcm")
        models.filter { it.role == "speech" && clip.exists() }.forEach { model ->
            val samples = ByteBuffer.wrap(clip.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val audio = FloatArray(samples.remaining()) { samples[it] / 32768f }
            for (backend in model.backends) timed("${model.name} load on $backend") {
                VoiceEngines.speech(this, model.engine, Backend.valueOf(backend.uppercase()), model.files)
            }.use { engine ->
                repeat(2) { show("heard: " + timed("transcribe") { engine.transcribe(audio) }.text) }
            }
        }
        val prompt = CleanupPrompt.load(this)
        models.filter { it.role == "cleanup" }.forEach { model ->
            for (backend in model.backends) timed("${model.name} load on $backend") {
                VoiceEngines.cleanup(this, model.engine, Backend.valueOf(backend.uppercase()), model.files)
            }.use { engine ->
                repeat(2) { show("cleaned: " + timed("clean") { engine.clean(prompt.text(), SENTENCE) }.text) }
            }
        }
    }

    private fun <T> timed(what: String, work: () -> T): T {
        val start = SystemClock.elapsedRealtime()
        return work().also { show("$what: ${SystemClock.elapsedRealtime() - start} ms") }
    }

    private fun show(line: String) = runOnUiThread { view.append("$line\n") }

    private companion object {
        const val SENTENCE = "um let's meet on tuesday no wait wednesday at uh three pm"
    }
}
