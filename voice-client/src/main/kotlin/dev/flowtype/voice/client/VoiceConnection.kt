package dev.flowtype.voice.client

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException

/**
 * The way to the ":voice" process, made when the first message is sent. Main thread only; [onReply]
 * and [onDied] are called there too. [onDied] says the process ended or can't be reached.
 */
internal class VoiceConnection(context: Context, private val flags: Int, onReply: (Message) -> Boolean, private val onDied: () -> Unit) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val replies = Messenger(Handler(Looper.getMainLooper(), onReply))
    private var service: Messenger? = null
    private var connection: ServiceConnection? = null
    private var pending: Message? = null

    /** A message waits for the connection. A later one takes its place. */
    val waiting: Boolean get() = pending != null

    fun send(message: Message) {
        message.replyTo = replies
        val to = service
        if (to == null) {
            pending = message
            connect()
            return
        }
        try {
            to.send(message)
        } catch (e: RemoteException) {
            onDied()
        }
    }

    fun close() {
        pending = null
        connection?.let(context::unbindService)
        connection = null
        service = null
    }

    private fun connect() {
        if (connection != null) return
        val new = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (connection !== this) return
                service = Messenger(binder)
                pending?.let { pending = null; send(it) }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                if (connection !== this) return
                service = null
                onDied()
            }

            override fun onBindingDied(name: ComponentName) {
                if (connection !== this) return
                context.unbindService(this)
                connection = null
                service = null
                onDied()
            }
        }
        connection = new
        if (!context.bindService(Intent().setClassName(context, VoiceProtocol.SERVICE_CLASS), new, Context.BIND_AUTO_CREATE or flags)) {
            connection = null
            main.post(onDied)
        }
    }
}
