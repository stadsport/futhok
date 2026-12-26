package dev.flowtype.app

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import dev.flowtype.voice.client.VoiceClient
import dev.flowtype.voice.client.VoiceProtocol

/**
 * Debug builds only, opened over adb: drives a voice session as the keyboard will (Phase 3 task 1),
 * from the main process. "Start clip" plays files/dictation-check.pcm instead of the microphone.
 * "Next mic tap plays the clip" does the same for the keyboard's mic key, whose text goes into the
 * field below it (task 5). "Clean up" asks the session for a cleanup (Phase 4 task 1) and shows
 * the clean text and how long it took after the raw text. The text is only shown, never written or logged.
 *
 * With the extra "clips", names of files in the files folder separated by commas, it plays each one
 * and writes only times and word counts to files/dictation-times.jsonl (Phase 4 task 5). The extra
 * "pauses" has the seconds to wait before each clip, for dictations after the models were freed.
 *
 * At the bottom it shows the keyboard's record of the last dictations ([dev.flowtype.ime.DictationRecord],
 * Phase 11 task 1): outcomes, times and counts, never words.
 *
 * With the extra "translate", the name of a file of test messages (eval/translation), it has the voice
 * process translate each and writes the translations and times to files/translations.jsonl (Phase 8 task 1).
 */
class DictationCheckActivity : Activity() {
    private lateinit var view: TextView
    private val lines = ArrayDeque<String>()
    private var startedAt = 0L
    private var level = 0f
    private var finalAt = 0L
    private lateinit var cleanUp: android.widget.CheckBox
    private val clips = ArrayDeque<String>()
    private var clip: String? = null
    private var listeningAt = 0L
    private var words = 0
    private var facts: dev.flowtype.voice.client.CleanupFacts? = null
    private val pauses = ArrayDeque<Long>()
    private lateinit var record: TextView
    private val toTranslate = ArrayDeque<org.json.JSONObject>()
    private var translating: org.json.JSONObject? = null
    private var askedAt = 0L

    private val translator by lazy {
        dev.flowtype.voice.client.TranslatorClient(this) { text, outcome ->
            val done = translating ?: return@TranslatorClient
            java.io.File(filesDir, "translations.jsonl").appendText(org.json.JSONObject().put("id", done.getString("id")).put("text", text)
                .put("outcome", outcome.name).put("ms", SystemClock.elapsedRealtime() - askedAt).toString() + "\n")
            translating = null
            show("${toTranslate.size} left, $outcome")
            // As in use, where the user is typing in between.
            view.postDelayed(::translateNext, 300)
        }
    }

    private fun translateNext() {
        val next = toTranslate.removeFirstOrNull() ?: return show("all translated")
        translating = next
        askedAt = SystemClock.elapsedRealtime()
        translator.translate(next.getString("text"), next.getString("from"), next.getString("to"))
    }

    private val client by lazy {
        VoiceClient(this, object : VoiceClient.Listener {
            override fun onState(state: VoiceProtocol.State) {
                if (state == VoiceProtocol.State.LISTENING) listeningAt = SystemClock.elapsedRealtime()
                show("state $state")
            }
            override fun onLevel(level: Float) { this@DictationCheckActivity.level = maxOf(this@DictationCheckActivity.level, level) }
            override fun onPartial(text: String) = show("partial: $text")
            override fun onFinal(text: String, ended: VoiceProtocol.Ended, cleaning: Boolean) {
                finalAt = SystemClock.elapsedRealtime()
                words = text.split(Regex("\\s+")).size
                if (!cleaning) next("no cleanup")
                show("final ($ended, peak level ${"%.2f".format(level)}${if (cleaning) ", cleaning" else ""}): $text")
            }
            override fun onCleaned(text: String, outcome: VoiceProtocol.Cleanup, facts: dev.flowtype.voice.client.CleanupFacts?) {
                this@DictationCheckActivity.facts = facts
                show("cleaned ($outcome, ${SystemClock.elapsedRealtime() - finalAt} ms after the final${facts?.let { "; $it" } ?: ""}): $text")
                next(outcome.name)
            }
            override fun onError(problem: VoiceProtocol.Problem, textSoFar: String) {
                show("error $problem, so far: $textSoFar")
                next("error $problem")
            }
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A 10-minute dictation check would otherwise end when the screen times out (task 6).
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = TextView(this).apply { textSize = 16f }
        record = TextView(this).apply { textSize = 12f; contentDescription = "dictation record"; setTextIsSelectable(true) }
        setContentView(android.widget.ScrollView(this).apply { addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            for ((label, action) in listOf<Pair<String, () -> Unit>>(
                "Start microphone" to { begin(null) },
                "Start clip" to { begin(Bundle().apply { putString(VoiceProtocol.KEY_DEBUG_CLIP, "dictation-check.pcm") }) },
                "Stop" to { client.stop() },
                "Cancel" to { client.cancel(); show("cancelled") },
                "Next mic tap plays the clip" to {
                    dev.flowtype.ime.Dictation.sDebugClip = "dictation-check.pcm"
                    show("the next mic tap plays the clip")
                },
                "Show the last dictations" to ::showRecord,
                "Forget them" to { dev.flowtype.ime.DictationRecord.clear(); showRecord() },
            )) addView(Button(context).apply { text = label; setOnClickListener { action() } })
            cleanUp = android.widget.CheckBox(context).apply { text = "Clean up"; isChecked = true }
            addView(cleanUp)
            addView(view)
            addView(EditText(context).apply {
                hint = "Field for the mic key"
                setText(intent.getStringExtra("text") ?: "")
                contentDescription = "dictation field"
                // `--ez translator true`: opens the keyboard's translator (Phase 8, tasks 1 and 2).
                if (intent.getBooleanExtra("translator", false)) privateImeOptions = dev.flowtype.ime.TranslatorBar.OPTION
                // `--ez private true`: a field that asks keyboards not to learn.
                if (intent.getBooleanExtra("private", false)) {
                    imeOptions = imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                }
            })
            addView(record)
        }) })
    }

    /** The newest first. */
    private fun showRecord() {
        val lines = dev.flowtype.ime.DictationRecord.lines().reversed()
        record.text = if (lines.isEmpty()) "No dictations since the keyboard started." else lines.joinToString("\n\n")
    }

    /** `--es copy TEXT [--ez sensitive true]` puts a text on the clipboard, to check clipboard history. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        val clip = android.content.ClipData.newPlainText("check", intent.getStringExtra("copy") ?: return)
        clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", intent.getBooleanExtra("sensitive", false))
        }
        getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
    }

    override fun onPostResume() {
        super.onPostResume()
        showRecord()
        intent.getStringExtra("translate")?.let { name ->
            intent.removeExtra("translate")
            java.io.File(filesDir, "translations.jsonl").delete()
            java.io.File(filesDir, name).forEachLine { toTranslate += org.json.JSONObject(it) }
            translateNext()
        }
        if (clip != null || clips.isNotEmpty()) return
        clips += intent.getStringExtra("clips")?.split(",").orEmpty()
        intent.removeExtra("clips")
        pauses += intent.getStringExtra("pauses")?.split(",").orEmpty().map { it.toLong() * 1000 }
        intent.removeExtra("pauses")
        if (clips.isNotEmpty()) view.postDelayed(::play, pauses.removeFirstOrNull() ?: 0)
    }

    private fun play() {
        clip = clips.removeFirstOrNull() ?: return
        begin(Bundle().apply { putString(VoiceProtocol.KEY_DEBUG_CLIP, clip) })
    }

    /** Writes how long the clip just played took, counted from its end, and plays the next. */
    private fun next(outcome: String) {
        val name = clip ?: return
        val now = SystemClock.elapsedRealtime()
        val clipMs = java.io.File(filesDir, name).length() / 32
        java.io.File(filesDir, "dictation-times.jsonl").appendText(org.json.JSONObject().put("clip", name).put("words", words).put("clipMs", clipMs)
            .put("finalMs", finalAt - listeningAt - clipMs).put("cleanMs", now - listeningAt - clipMs).put("outcome", outcome).apply {
                facts?.let { put("cold", it.cold).put("loadWaitMs", it.loadWaitMs).put("tookMs", it.tookMs).put("pieces", it.pieces).put("ahead", it.ahead).put("refused", it.refused.name) }
            }.toString() + "\n")
        clip = null
        facts = null
        if (clips.isEmpty()) show("all clips played") else view.postDelayed(::play, pauses.removeFirstOrNull() ?: 1500)
    }

    private fun begin(extras: Bundle?) {
        lines.clear()
        level = 0f
        startedAt = SystemClock.elapsedRealtime()
        client.start((extras ?: Bundle()).apply { putBoolean(VoiceProtocol.KEY_CLEANUP, cleanUp.isChecked) })
    }

    private fun show(line: String) {
        lines.addLast("+${SystemClock.elapsedRealtime() - startedAt} ms $line")
        while (lines.size > 8) lines.removeFirst()
        view.text = lines.joinToString("\n")
    }

    override fun onStop() {
        super.onStop()
        client.disconnect()
        toTranslate.clear()
        translator.disconnect()
    }
}
