package dev.flowtype.models

import android.app.job.JobParameters
import android.app.job.JobService
import android.net.Network
import android.os.SystemClock
import java.io.IOException
import java.net.HttpURLConnection
import kotlin.concurrent.thread

/** Runs a requested download in the ":models" process, whenever Android finds a fitting network. */
internal class DownloadJob : JobService() {
    private class Run(val fetcher: FileFetcher, val network: Network) {
        @Volatile var stopped = false
    }

    private var run: Run? = null

    override fun onStartJob(params: JobParameters): Boolean {
        ModelsProcess.require()
        val store = ModelStore(this)
        val request = store.downloads.request
        val network = params.network
        if (request == null || request.paused || network == null) return false
        begin(params, store, request, network)
        return true
    }

    private fun begin(params: JobParameters, store: ModelStore, request: DownloadRequest, network: Network) {
        // Every connection goes over the network Android chose, so never over mobile data by accident.
        val fetcher = FileFetcher(store.installation.files, Web({ url -> network.openConnection(url) as HttpURLConnection }))
        val current = Run(fetcher, network)
        run = current
        val notification = DownloadNotification(this)
        notification.attach(params, store.downloads.status)
        thread(name = "download") { download(params, store, request, current, notification) }
    }

    private fun download(params: JobParameters, store: ModelStore, request: DownloadRequest, run: Run,
            notification: DownloadNotification) {
        var last = DownloadStatus(DownloadStatus.State.DOWNLOADING)
        // Only one at a time touches the files: a stopped run may still be finishing.
        val result = synchronized(LOCK) {
            val manifest = store.lists.newest()
            val models = manifest?.let(request::models)
            if (manifest == null || models == null) {
                FileFetcher.Result.Failed(Problem.NO_LIST)
            } else {
                val fetcher = BundleFetcher(store.installation.files, run.fetcher)
                var reported = 0L
                val fetched = fetcher.fetch(store.installation.notYetIn(request, fetcher.files(manifest, models))) { done, total ->
                    last = DownloadStatus(DownloadStatus.State.DOWNLOADING, done, total)
                    val now = SystemClock.elapsedRealtime()
                    if (now - reported >= REPORT_MS && !run.stopped) {
                        reported = now
                        store.downloads.status = last
                        notification.update(params, last)
                    }
                }
                if (fetched == FileFetcher.Result.Done) install(store, manifest, request, models, run) else fetched
            }
        }
        // After a stop, Android or the user has already decided what comes next.
        if (run.stopped && result != FileFetcher.Result.Done) return
        val problem = (result as? FileFetcher.Result.Failed)?.problem
        val end = when {
            result == FileFetcher.Result.Stopped -> DownloadStatus.State.WAITING
            problem == null -> DownloadStatus.State.DONE
            problem.passing -> DownloadStatus.State.WAITING
            else -> DownloadStatus.State.FAILED
        }
        store.downloads.status = last.copy(state = end, problem = problem)
        notification.finish(end)
        jobFinished(params, end == DownloadStatus.State.WAITING)
        if (end == DownloadStatus.State.DONE) SelfTest(this).afterInstall()
    }

    private fun install(store: ModelStore, manifest: ModelManifest, request: DownloadRequest, models: List<String>, run: Run): FileFetcher.Result = try {
        val installed = store.installation.install(manifest, request.bundle, models) {
            !run.stopped && store.downloads.request?.paused == false
        }
        if (installed) store.installation.clean() // the previous bundle's files, if nothing uses them
        if (installed) FileFetcher.Result.Done else FileFetcher.Result.Stopped
    } catch (e: IOException) {
        FileFetcher.Result.Failed(Problem.NO_SPACE)
    }

    /** Whether Android should run the job again. What is here is kept either way. */
    override fun onStopJob(params: JobParameters): Boolean {
        endRun()
        DownloadNotification(this).remove()
        val downloads = ModelStore(this).downloads
        if (params.stopReason == JobParameters.STOP_REASON_USER) {
            // Stopped from Android's own list of running apps.
            downloads.request = downloads.request?.copy(paused = true)
            return false
        }
        val request = downloads.request
        if (request == null || request.paused) return false
        downloads.status = downloads.status.copy(state = DownloadStatus.State.WAITING)
        return true
    }

    /** Android moved the job to another network that fits: continue there. */
    override fun onNetworkChanged(params: JobParameters) {
        val store = ModelStore(this)
        val request = store.downloads.request ?: return
        val network = params.network ?: return
        if (network == run?.network) return // only its details changed
        endRun()
        begin(params, store, request, network)
    }

    private fun endRun() {
        run?.run { stopped = true; fetcher.stop() }
        run = null
    }

    private companion object {
        const val REPORT_MS = 1_000L
        val LOCK = Any()
    }
}
