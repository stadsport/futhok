package dev.flowtype.spike.mic

import android.Manifest
import android.app.KeyguardManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.Process
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import dev.flowtype.spike.mic.Protocol.LOG_TAG

/** Opens the microphone in the `:voice` process and reports sound levels to the keyboard. */
class VoiceCaptureService : Service() {
    private var session: Session? = null

    private val messenger = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                Protocol.START -> start(msg.replyTo, msg.data.getLong(Protocol.KEY_REQUESTED_AT))
                Protocol.STOP -> stop("requested")
                Protocol.KILL -> {
                    Log.i(LOG_TAG, "voice: killing own process")
                    Process.killProcess(Process.myPid())
                }
            }
        }
    })

    override fun onCreate() {
        super.onCreate()
        Log.i(LOG_TAG, "voice: created pid=${Process.myPid()}")
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    override fun onUnbind(intent: Intent): Boolean {
        // Also runs if the keyboard process dies, so the microphone never outlives it.
        stop("unbound")
        return false
    }

    override fun onDestroy() {
        stop("destroyed")
        super.onDestroy()
    }

    private fun start(client: Messenger, requestedAt: Long) {
        stop("restarted")
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            send(client, Protocol.NO_PERMISSION)
            return
        }
        session = Session(client, requestedAt).also { it.start() }
    }

    private fun stop(reason: String) {
        session?.let {
            Log.i(LOG_TAG, "voice: stopping ($reason)")
            it.finish()
        }
        session = null
    }

    private inner class Session(private val client: Messenger, private val requestedAt: Long) : Thread("mic") {
        @Volatile private var running = true

        fun finish() {
            running = false
            join(1_000)
        }

        override fun run() {
            var record: AudioRecord? = null
            val buffer = ShortArray(SAMPLE_RATE / 10)
            try {
                record = open()
                record.startRecording()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "could not start recording" }
                val locked = capture(record, buffer)
                Log.i(LOG_TAG, "voice: ended locked=$locked")
                send(client, if (locked) Protocol.LOCKED else Protocol.STOPPED)
            } catch (e: Exception) {
                Log.w(LOG_TAG, "voice: capture failed", e)
                send(client, Protocol.ERROR, Bundle().apply { putString(Protocol.KEY_ERROR, e.message ?: e.javaClass.simpleName) })
            } finally {
                record?.release()
                buffer.fill(0)
            }
        }

        // The caller checked the permission; a late revocation surfaces as SecurityException.
        @android.annotation.SuppressLint("MissingPermission")
        private fun open(): AudioRecord {
            val minBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            check(minBytes > 0) { "unsupported audio format" }
            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBytes, SAMPLE_RATE * 2), // one second
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                error("microphone unavailable")
            }
            return record
        }

        /** Returns true if recording ended because the phone was locked or went to sleep. */
        private fun capture(record: AudioRecord, buffer: ShortArray): Boolean {
            val stats = CaptureStats(SAMPLE_RATE)
            var startMs = -1L
            var wasSilenced: Boolean? = null
            var lastLogMs = 0L
            var lastLockCheckMs = 0L
            while (running) {
                val count = record.read(buffer, 0, buffer.size)
                check(count >= 0) { "read failed ($count)" }
                val now = SystemClock.elapsedRealtime()
                if (now - lastLockCheckMs >= LOCK_CHECK_MS) {
                    // Android doesn't always tell the keyboard it was hidden when folding locks the phone.
                    if (isLockedOrAsleep()) return true
                    lastLockCheckMs = now
                }
                stats.add(buffer, count, now)
                if (startMs < 0 && count > 0) startMs = now - requestedAt

                val silenced = record.activeRecordingConfiguration?.isClientSilenced ?: false
                if (silenced != wasSilenced || now - lastLogMs >= 1_000) {
                    Log.i(
                        LOG_TAG,
                        "voice: recordedMs=${stats.samples * 1000 / SAMPLE_RATE} db=${stats.levelDb} startMs=$startMs " +
                            "zeroMs=${stats.longestZeroMs} gapMs=${stats.longestGapMs} silenced=$silenced",
                    )
                    wasSilenced = silenced
                    lastLogMs = now
                }
                val delivered = send(
                    client,
                    Protocol.LEVEL,
                    Bundle().apply {
                        putLong(Protocol.KEY_START_MS, startMs)
                        putLong(Protocol.KEY_RECORDED_MS, stats.samples * 1000 / SAMPLE_RATE)
                        putInt(Protocol.KEY_DB, stats.levelDb)
                        putLong(Protocol.KEY_ZERO_MS, stats.longestZeroMs)
                        putLong(Protocol.KEY_GAP_MS, stats.longestGapMs)
                        putBoolean(Protocol.KEY_SILENCED, silenced)
                    },
                )
                if (!delivered) return false
            }
            return false
        }
    }

    private fun isLockedOrAsleep() =
        getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !getSystemService(PowerManager::class.java).isInteractive

    private fun send(client: Messenger, what: Int, data: Bundle = Bundle.EMPTY): Boolean = try {
        client.send(Message.obtain(null, what).apply { this.data = data })
        true
    } catch (_: RemoteException) {
        false
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val LOCK_CHECK_MS = 250L
    }
}
