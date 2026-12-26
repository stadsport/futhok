package dev.flowtype.models

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException

/** A model that passed its self-test, and the backend it passed on. */
data class Working(val model: InstalledModel, val backend: String)

/** Whether voice can be used, for the settings. */
data class VoiceState(val phase: Phase, val speech: Working? = null, val cleanup: Working? = null,
    /** The models for added languages that passed. */
    val languages: List<Working> = emptyList()) {
    enum class Phase {
        NOT_INSTALLED,
        /** Something is still to be tested. */
        TESTING,
        /** All is tested. A model that is null here failed everywhere it could run. */
        TESTED,
    }
}

/**
 * Tests the installed models, from any process. [SelfTestJob] supervises from the ":models"
 * process; the models run in the ":voice" process, which calls [run]. Nothing here needs a
 * connection or starts a download: [ModelDownloads.replacement] is offered to the user.
 */
class SelfTest(context: Context) {
    private val context = context.applicationContext
    private val store = ModelStore(this.context)

    fun state(): VoiceState {
        val bundle = store.installation.current() ?: return VoiceState(VoiceState.Phase.NOT_INSTALLED)
        val record = store.tests.record
        val phase = if (record.next(bundle.models) != null) VoiceState.Phase.TESTING else VoiceState.Phase.TESTED
        return VoiceState(phase, record.working(bundle, "speech"), record.working(bundle, "cleanup"),
            bundle.languages.mapNotNull { record.working(bundle, InstalledModel.speechFor(it)) })
    }

    /** Tests what is new. */
    internal fun afterInstall() = startIfNeeded()

    /** Tests what is new since the last time: a model, the app or Android. */
    fun startIfNeeded() {
        if (!store.tests.needed()) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, SelfTestJob::class.java))
            .setOverrideDeadline(0) // now; a job must name some condition
            .setPersisted(true)
        context.getSystemService(JobScheduler::class.java).schedule(job.build())
    }

    /**
     * Starts the tests if they are needed but Android dropped them, as after a force stop. For a
     * screen that shows them; it leaves running ones alone.
     */
    fun resumeIfDropped() {
        if (context.getSystemService(JobScheduler::class.java).getPendingJob(JOB_ID) == null) startIfNeeded()
    }

    /** Tests everything again, when the user asks. */
    fun restart() {
        store.tests.reset()
        startIfNeeded()
    }

    /** For the ":voice" process: tests until nothing is left. If a model hangs, this ends the process. */
    fun run(limitMs: Long, attempt: (InstalledModel, String) -> Boolean) {
        store.tests.recover(::crashed)
        store.tests.run(Process.myPid(), limitMs, die = { Process.killProcess(Process.myPid()) }, attempt = attempt)
    }

    internal fun needed(): Boolean = store.tests.needed()

    /** Whether Android recorded a crash for this process of ours. */
    private fun crashed(pid: Int): Boolean =
        context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, pid, 0)
            .any { it.reason == ApplicationExitInfo.REASON_CRASH || it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }

    companion object {
        /** In the voice module, which this one cannot see; its tests check the name. */
        const val SERVICE_CLASS = "dev.flowtype.voice.SelfTestService"
        private const val JOB_ID = 3
    }
}

/**
 * Supervises the self-tests from outside the process they run in. It connects to the service in
 * ":voice", which tests and then answers. If a model brings that process down, this connects again,
 * and the tests go on with the next backend. (Jobs in ":voice" itself would not do: Android starts
 * no jobs in a process that crashed twice within minutes.)
 */
internal class SelfTestJob : JobService() {
    private val handler = Handler(Looper.getMainLooper())
    private var connection: ServiceConnection? = null
    private var starts = 0

    override fun onStartJob(params: JobParameters): Boolean {
        if (!SelfTest(this).needed()) return false
        starts = 0
        connect(params)
        return true
    }

    private fun connect(params: JobParameters) {
        if (++starts > MAX_STARTS) return finish(params)
        val answer = Messenger(Handler(Looper.getMainLooper()) { finish(params); true })
        val new = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                try {
                    Messenger(service).send(Message.obtain().apply { replyTo = answer })
                } catch (e: RemoteException) {
                    // It died just now; onServiceDisconnected follows.
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                if (connection !== this) return
                disconnect()
                // Gives Android a moment to write down why the process ended.
                handler.postDelayed({ connect(params) }, RESTART_MS)
            }
        }
        connection = new
        if (!bindService(Intent().setClassName(this, SelfTest.SERVICE_CLASS), new, Context.BIND_AUTO_CREATE)) finish(params)
    }

    private fun disconnect() {
        handler.removeCallbacksAndMessages(null)
        connection?.let(::unbindService)
        connection = null
    }

    private fun finish(params: JobParameters) {
        disconnect()
        jobFinished(params, false)
    }

    override fun onStopJob(params: JobParameters): Boolean {
        disconnect()
        return SelfTest(this).needed()
    }

    private companion object {
        const val RESTART_MS = 1_000L

        /** More than three models can need: each has at most a few backends, with up to three tries. */
        const val MAX_STARTS = 20
    }
}

/** After an app update or a restart (as after an Android update), tests the models if that is new to them. */
internal class SystemChanged : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED || intent.action == Intent.ACTION_BOOT_COMPLETED) {
            SelfTest(context).startIfNeeded()
        }
    }
}
