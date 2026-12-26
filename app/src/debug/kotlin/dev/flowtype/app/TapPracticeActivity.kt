package dev.flowtype.app

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import dev.flowtype.ime.TapRecorder

/**
 * Debug builds only: prompts sentences to type with FlowType, whose keyboard saves where each tap
 * landed (dev.flowtype.ime.TapRecorder, docs/TYPING_EVAL.md, "Real taps"). Each of the Fold's screens
 * keeps its own place in the list, as fingers reach differently on them; folding switches between them.
 */
class TapPracticeActivity : Activity() {
    private lateinit var sentences: List<String>
    private lateinit var progress: TextView
    private lateinit var bar: ProgressBar
    private lateinit var prompt: TextView
    private lateinit var field: PracticeField
    private lateinit var again: Button
    private val prefs by lazy { getSharedPreferences("tap_practice", Context.MODE_PRIVATE) }
    private val screen get() = if (resources.configuration.smallestScreenWidthDp >= 600) "main" else "cover"
    private val index get() = prefs.getInt("$screen.index", 0)
    private val round get() = prefs.getInt("$screen.round", 0)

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
        sentences = resources.openRawResource(R.raw.tap_practice_sentences).bufferedReader()
            .readLines().map { it.trim() }.filter { it.isNotEmpty() }
        val dp = resources.displayMetrics.density
        fun text(sizeSp: Float) = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            gravity = Gravity.CENTER
        }
        fun top(margin: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (margin * dp).toInt() }
        progress = text(14f)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = sentences.size }
        prompt = text(26f).apply { setTextColor(getColor(if (resources.configuration.isNightModeActive) android.R.color.white else android.R.color.black)) }
        field = PracticeField(this).apply {
            // Raw typing: no suggestions, corrections or capitals, so every tap is seen as it landed.
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_NEXT
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setOnEditorActionListener { _, _, _ ->
                if (this.text.isNotBlank()) next()
                true
            }
        }
        again = Button(this).apply {
            setText(R.string.tap_practice_again)
            setOnClickListener {
                prefs.edit().putInt("$screen.round", round + 1).putInt("$screen.index", 0).apply()
                show()
            }
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(22f).apply { setText(R.string.tap_practice_title) })
            addView(text(14f).apply { setText(R.string.tap_practice_intro) }, top(6))
            addView(progress, top(12))
            addView(bar, top(4))
            addView(prompt, top(16))
            addView(field, top(8))
            addView(again, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })
        }
        val pad = (20 * dp).toInt()
        setContentView(ScrollView(this).apply {
            addView(page)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                view.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom)
                insets
            }
        })
        show()
    }

    /** The keyboard only comes up once the window can take it. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && field.visibility == View.VISIBLE) {
            field.requestFocus()
            field.post { getSystemService(InputMethodManager::class.java).showSoftInput(field, 0) }
        }
    }

    private fun next() {
        prefs.edit().putInt("$screen.index", index + 1).apply()
        show()
    }

    private fun show() {
        val done = index >= sentences.size
        field.setText("")
        bar.progress = index
        progress.text = getString(if (screen == "main") R.string.tap_practice_inner else R.string.tap_practice_outer,
            minOf(index + 1, sentences.size), sentences.size)
        again.visibility = if (done) View.VISIBLE else View.GONE
        field.visibility = if (done) View.GONE else View.VISIBLE
        if (done) {
            prompt.setText(if (screen == "main") R.string.tap_practice_done_inner else R.string.tap_practice_done_outer)
            field.option = ""
            return
        }
        prompt.text = sentences[index]
        field.option = "${TapRecorder.OPTION}:$index:$round"
        field.requestFocus()
        getSystemService(InputMethodManager::class.java).restartInput(field)
    }
}
