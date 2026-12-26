package dev.flowtype.app

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dev.flowtype.models.DownloadStatus
import dev.flowtype.models.ModelDownloads
import dev.flowtype.models.SelfTest
import dev.flowtype.models.VoiceState

/** Debug builds only: starts and watches model downloads (docs/MODELS.md), opened over adb. */
class ModelDownloadsActivity : Activity() {
    private lateinit var downloads: ModelDownloads
    private lateinit var text: TextView
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        downloads = ModelDownloads(this)
        text = TextView(this).apply { textSize = 18f }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(text)
            for ((label, action) in listOf<Pair<String, () -> Unit>>(
                "Start or continue" to { downloads.start() },
                "Pause" to { downloads.pause() },
                "Cancel" to { downloads.cancel() },
                "Check for update" to { downloads.checkForUpdate() },
                "Delete models" to { downloads.delete() },
                "Test models again" to { SelfTest(this@ModelDownloadsActivity).restart() },
            )) addView(Button(context).apply { this.text = label; setOnClickListener { action(); show() } })
        })
    }

    override fun onResume() {
        super.onResume()
        show()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    private fun show() {
        handler.removeCallbacksAndMessages(null)
        downloads.resumeIfDropped()
        val status = downloads.status()
        text.text = listOf(
            describe(status),
            downloads.installed()?.let { "installed: version ${it.version}, ${it.models.joinToString { m -> m.name }}" } ?: "nothing installed",
            downloads.available()?.let { "available: version ${it.version}, ${it.bytes / 1_000_000} MB" } ?: "nothing newer",
            describe(SelfTest(this).state()),
            if (downloads.supported()) "enough memory for voice" else "too little memory for voice",
            if (downloads.canCheck) "last check: ${downloads.lastCheck()}" else "no address to check",
        ).joinToString("\n")
        handler.postDelayed(::show, 1000)
    }

    private fun describe(s: VoiceState) =
        "voice: ${s.phase}, speech on ${s.speech?.let { "${it.model.name}/${it.backend}" }}, cleanup on ${s.cleanup?.let { "${it.model.name}/${it.backend}" }}"

    private fun describe(s: DownloadStatus) =
        "${s.state}${s.problem?.let { " ($it)" }.orEmpty()}\n${s.done / 1_000_000} of ${s.total / 1_000_000} MB"
}
