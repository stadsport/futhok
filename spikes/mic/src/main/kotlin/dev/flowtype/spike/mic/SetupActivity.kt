package dev.flowtype.spike.mic

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Walks through setup. A keyboard can't ask for microphone access itself; only an activity can. */
class SetupActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (16 * resources.displayMetrics.density).toInt()
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setOnApplyWindowInsetsListener { view, insets ->
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                    view.setPadding(padding + bars.left, padding + bars.top, padding + bars.right, padding + bars.bottom)
                    WindowInsets.CONSUMED
                }
                addView(TextView(context).apply { setText(R.string.setup_intro) })
                addView(button(R.string.grant_mic) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 0) })
                addView(button(R.string.enable_keyboard) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) })
                addView(button(R.string.choose_keyboard) { getSystemService(InputMethodManager::class.java).showInputMethodPicker() })
                addView(EditText(context).apply { setHint(R.string.try_here) })
            },
        )
    }

    override fun onStart() {
        super.onStart()
        isOnScreen = true
    }

    override fun onStop() {
        isOnScreen = false
        super.onStop()
    }

    private fun button(label: Int, onClick: () -> Unit) = Button(this).apply {
        setText(label)
        setOnClickListener { onClick() }
    }

    companion object {
        /** While this screen is visible Android allows the microphone anyway, so results prove nothing. */
        var isOnScreen = false
            private set
    }
}
