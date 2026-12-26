package dev.flowtype.spike.mic

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import dev.flowtype.spike.mic.Protocol.LOG_TAG

/** A keyboard with one job: ask `:voice` to record, and show what comes back. */
class MicImeService : InputMethodService() {
    private val main = Handler(Looper.getMainLooper())
    private var bound = false
    private var voice: Messenger? = null
    private var pendingStart = false
    private var recording = false
    private var passwordField = false
    private var status = ""

    private var statusView: TextView? = null
    private var levelView: ProgressBar? = null
    private var micButton: Button? = null

    private val stopAfterHide = Runnable { stopMic("keyboard hidden") }

    private val replies = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            // Levels already in flight when the user stops must not revive the recording state.
            if (!recording) return
            when (msg.what) {
                Protocol.LEVEL -> showLevel(msg.data)
                Protocol.STOPPED -> finished(getString(R.string.status_idle))
                Protocol.LOCKED -> finished(getString(R.string.status_locked))
                Protocol.NO_PERMISSION -> finished(getString(R.string.status_no_permission))
                Protocol.ERROR -> finished(getString(R.string.status_error, msg.data.getString(Protocol.KEY_ERROR)))
            }
        }
    })

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            Log.i(LOG_TAG, "ime: voice connected")
            voice = Messenger(service)
            if (pendingStart) sendStart()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            // BIND_AUTO_CREATE makes Android restart the process and reconnect.
            Log.i(LOG_TAG, "ime: voice died, recording=$recording")
            voice = null
            if (recording) finished(getString(R.string.status_died))
        }
    }

    override fun onCreate() {
        super.onCreate()
        status = getString(R.string.status_idle)
    }

    override fun onCreateInputView(): View {
        val padding = (12 * resources.displayMetrics.density).toInt()
        val statusText = TextView(this).apply { minLines = 2 }
        val level = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = -CaptureStats.SILENCE_DB }
        val mic = button(R.string.mic_start) { if (recording) stopMic("button") else startMic() }
        statusView = statusText
        levelView = level
        micButton = mic

        val buttons = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(mic)
            addView(button(R.string.kill_voice) { send(Protocol.KILL) })
            addView(button(R.string.switch_keyboard) { switchToNextInputMethod(false) })
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            val background = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.colorBackground, background, true)
            setBackgroundColor(background.data)
            setOnApplyWindowInsetsListener { view, insets ->
                // A hidden or transparent navigation bar can report zero height while its gesture
                // area still swallows taps, so clear whichever is larger.
                val bars = insets.getInsets(
                    WindowInsets.Type.navigationBars() or WindowInsets.Type.mandatorySystemGestures(),
                )
                Log.i(
                    LOG_TAG,
                    "ime: insets used=${bars.bottom} navBar=${insets.getInsets(WindowInsets.Type.navigationBars()).bottom}",
                )
                view.setPadding(padding + bars.left, padding, padding + bars.right, padding + bars.bottom)
                insets
            }
            addView(statusText)
            addView(level)
            addView(buttons)
            render()
        }
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        Log.i(LOG_TAG, "ime: shown widthDp=${resources.configuration.screenWidthDp} recording=$recording")
        main.removeCallbacks(stopAfterHide)
        passwordField = FieldPolicy.isPassword(info.inputType)
        if (passwordField) stopMic("password field")
        if (!recording) status = getString(if (passwordField) R.string.status_password else R.string.status_idle)
        render()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        Log.i(LOG_TAG, "ime: hidden recording=$recording")
        // Folding the phone hides and reshows the keyboard, so wait before stopping.
        if (recording) main.postDelayed(stopAfterHide, HIDE_GRACE_MS)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        Log.i(LOG_TAG, "ime: configuration widthDp=${newConfig.screenWidthDp} recording=$recording")
        super.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        recording = false
        if (bound) unbindService(connection)
        super.onDestroy()
    }

    private fun startMic() {
        if (passwordField) return
        recording = true
        pendingStart = true
        status = getString(R.string.status_starting)
        render()
        if (voice != null) {
            sendStart()
        } else if (!bound) {
            // Including capabilities lets :voice use the keyboard's foreground microphone access.
            bound = bindService(
                Intent(this, VoiceCaptureService::class.java),
                connection,
                Context.BIND_AUTO_CREATE or Context.BIND_INCLUDE_CAPABILITIES,
            )
            if (!bound) finished(getString(R.string.status_error, "bind failed"))
        }
    }

    private fun sendStart() {
        pendingStart = false
        Log.i(LOG_TAG, "ime: start widthDp=${resources.configuration.screenWidthDp} testAppOnScreen=${SetupActivity.isOnScreen}")
        send(Protocol.START, Bundle().apply { putLong(Protocol.KEY_REQUESTED_AT, SystemClock.elapsedRealtime()) })
    }

    private fun stopMic(reason: String) {
        main.removeCallbacks(stopAfterHide)
        if (!recording) return
        Log.i(LOG_TAG, "ime: stop ($reason)")
        send(Protocol.STOP)
        finished(getString(R.string.status_idle))
    }

    private fun finished(message: String) {
        recording = false
        pendingStart = false
        status = message
        render()
    }

    private fun send(what: Int, data: Bundle = Bundle.EMPTY) {
        try {
            voice?.send(Message.obtain(null, what).apply {
                this.data = data
                replyTo = replies
            })
        } catch (_: RemoteException) {
            // onServiceDisconnected reports this to the user.
        }
    }

    private fun showLevel(data: Bundle) {
        status = if (data.getBoolean(Protocol.KEY_SILENCED)) {
            getString(R.string.status_blocked)
        } else {
            getString(
                R.string.status_recording,
                data.getLong(Protocol.KEY_RECORDED_MS) / 1000,
                data.getInt(Protocol.KEY_DB),
                data.getLong(Protocol.KEY_START_MS),
                data.getLong(Protocol.KEY_ZERO_MS),
                data.getLong(Protocol.KEY_GAP_MS),
            )
        }
        if (SetupActivity.isOnScreen) status = getString(R.string.status_not_counted) + "\n" + status
        levelView?.progress = data.getInt(Protocol.KEY_DB) - CaptureStats.SILENCE_DB
        render()
    }

    private fun render() {
        statusView?.text = status
        micButton?.setText(if (recording) R.string.mic_stop else R.string.mic_start)
        micButton?.isEnabled = !passwordField
        if (!recording) levelView?.progress = 0
    }

    private fun button(label: Int, onClick: () -> Unit) = Button(this).apply {
        setText(label)
        setOnClickListener { onClick() }
    }

    private companion object {
        const val HIDE_GRACE_MS = 2_000L
    }
}
