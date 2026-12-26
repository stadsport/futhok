package dev.flowtype.app

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.flowtype.ime.SwipeRecorder
import java.io.File
import org.json.JSONException
import org.json.JSONObject

/**
 * Debug builds only (Phase 1 task 10d): prompts words to swipe with FlowType, whose keyboard
 * then saves each swipe's finger path with the prompted word (dev.flowtype.ime.SwipeRecorder).
 * The recordings stay in the app's private files until read over USB
 * (docs/TYPING_EVAL.md, "Real swipes").
 */
class SwipePracticeActivity : Activity() {
    private lateinit var words: List<String>
    private lateinit var progress: TextView
    private lateinit var prompt: TextView
    private lateinit var result: TextView
    private lateinit var field: PracticeField
    private val handler = Handler(Looper.getMainLooper())
    private val file by lazy { File(filesDir, SwipeRecorder.FILE) }
    private val prefs by lazy { getSharedPreferences("swipe_practice", Context.MODE_PRIVATE) }
    private var index = 0
    // A pass through the list; the first is 0. "Start again" begins the next, for another screen,
    // without replacing the earlier round's swipes.
    private var round = 0
    private lateinit var again: Button
    private var advancing = false

    /** The text field that tells FlowType's keyboard which word is being practised. */
    private class PracticeField(context: Context) : EditText(context) {
        var option = ""

        override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
            val connection = super.onCreateInputConnection(outAttrs)
            outAttrs.privateImeOptions = option
            outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            return connection
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        super.onCreate(savedInstanceState)
        words = resources.openRawResource(R.raw.swipe_practice_words).bufferedReader()
            .readLines().map { it.trim() }.filter { it.isNotEmpty() }
        index = prefs.getInt("index", 0)
        round = prefs.getInt("round", 0)
        val dp = resources.displayMetrics.density
        fun text(sizeSp: Float) = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            gravity = Gravity.CENTER
        }
        progress = text(14f)
        prompt = text(44f)
        result = text(18f)
        field = PracticeField(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (!advancing && !s.isNullOrBlank()) {
                        handler.removeCallbacks(check)
                        handler.postDelayed(check, 150)
                    }
                }
            })
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(Button(context).apply {
                setText(R.string.swipe_practice_back)
                setOnClickListener { redoPrevious() }
            })
            addView(Button(context).apply {
                setText(R.string.swipe_practice_skip)
                setOnClickListener { show(index + 1) }
            })
        }
        again = Button(this).apply {
            setText(R.string.swipe_practice_again)
            setOnClickListener {
                round++
                prefs.edit().putInt("round", round).apply()
                result.text = ""
                show(0)
            }
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(24f).apply { setText(R.string.swipe_practice_title) })
            addView(text(14f).apply { setText(R.string.swipe_practice_intro) },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (8 * dp).toInt() })
            addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (16 * dp).toInt() })
            addView(prompt, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (16 * dp).toInt() })
            addView(field, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(result, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(buttons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(again, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        val pad = (24 * dp).toInt()
        setContentView(ScrollView(this).apply {
            addView(page)
            // Edge to edge: keep clear of the status bar, navigation bar and keyboard.
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                view.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom)
                insets
            }
        })
        show(index)
    }

    /** A line of the practice file, or null for a blank or damaged one (a crash mid-write). */
    private fun parse(line: String): JSONObject? =
        if (line.isBlank()) null else try { JSONObject(line) } catch (e: JSONException) { null }

    /** Index of the last saved swipe, if it is in this round, or -1. */
    private fun lastSavedIndex(): Int {
        if (!file.exists()) return -1
        val last = file.useLines { lines -> lines.mapNotNull(::parse).lastOrNull() } ?: return -1
        return if (last.has("points") && last.optInt("round", 0) == round) last.getInt("index") else -1
    }

    /** Words with a saved swipe: a later swipe of the same word replaces it, a discard drops it. */
    private fun savedCount(): Int {
        if (!file.exists()) return 0
        val saved = HashSet<Int>()
        file.useLines { lines ->
            for (line in lines) {
                val o = parse(line) ?: continue
                if (o.optInt("round", 0) != round) continue
                if (o.has("discard")) saved.remove(o.getInt("discard")) else saved.add(o.getInt("index"))
            }
        }
        return saved.size
    }

    private fun show(newIndex: Int) {
        index = newIndex.coerceIn(0, words.size)
        prefs.edit().putInt("index", index).apply()
        advancing = true
        field.setText("")
        advancing = false
        progress.text = getString(R.string.swipe_practice_progress, minOf(index + 1, words.size), words.size, savedCount()) +
            if (round > 0) " · " + getString(R.string.swipe_practice_round, round + 1) else ""
        again.visibility = if (index >= words.size) View.VISIBLE else View.GONE
        if (index >= words.size) {
            prompt.setText(R.string.swipe_practice_done)
            field.option = ""
            field.isEnabled = false
        } else {
            prompt.text = words[index]
            field.option = "${SwipeRecorder.OPTION}:$index:${words[index]}" + if (round > 0) ":$round" else ""
            field.isEnabled = true
        }
        field.requestFocus()
        getSystemService(InputMethodManager::class.java).restartInput(field)
    }

    private val check = Runnable {
        val typed = field.text.toString().trim()
        if (typed.isEmpty() || index >= words.size) return@Runnable
        if (lastSavedIndex() != index) {
            // Letters were tapped, not swiped: nothing was saved.
            result.setText(R.string.swipe_practice_tap)
            advancing = true
            field.setText("")
            advancing = false
            return@Runnable
        }
        val word = words[index]
        result.text = if (typed.equals(word, ignoreCase = true)) {
            getString(R.string.swipe_practice_right, word)
        } else {
            getString(R.string.swipe_practice_wrong, typed)
        }
        advancing = true
        handler.postDelayed({ show(index + 1) }, 500)
    }

    /** Marks the previous word's swipe as discarded and asks for it again. */
    private fun redoPrevious() {
        if (index == 0) return
        SwipeRecorderFile.discard(file, index - 1, round)
        result.text = ""
        show(index - 1)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}

/** Discard markers in the practice file: a later record for the same word replaces it anyway. */
private object SwipeRecorderFile {
    fun discard(file: File, index: Int, round: Int) {
        val r = if (round > 0) ",\"round\":$round" else ""
        file.appendText("{\"v\":${SwipeRecorder.VERSION},\"discard\":$index$r}\n")
    }
}
