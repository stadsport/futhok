package dev.flowtype.models

import android.app.ActivityManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.PersistableBundle

/**
 * Starts, pauses and cancels model downloads, from any process. It uses no network itself: it asks
 * Android to run [DownloadJob] in the ":models" process.
 */
class ModelDownloads(context: Context) {
    private val context = context.applicationContext
    private val store = ModelStore(this.context)
    private val scheduler = this.context.getSystemService(JobScheduler::class.java)

    fun status(): DownloadStatus {
        val status = store.downloads.status
        val request = store.downloads.request
        return when {
            status.state == DownloadStatus.State.DONE || status.state == DownloadStatus.State.FAILED -> status
            request == null -> DownloadStatus(DownloadStatus.State.IDLE)
            request.paused -> status.copy(state = DownloadStatus.State.PAUSED)
            // Its process ended without a word, and Android will run it again.
            status.state == DownloadStatus.State.DOWNLOADING && silent() -> status.copy(state = DownloadStatus.State.WAITING)
            else -> status
        }
    }

    /**
     * Downloads the bundle of this [size], or without one continues an unfinished download, else
     * updates what is installed, else gets what is recommended. Call it from a visible screen:
     * Android lets an app start a long transfer only while the user is looking at it. Does nothing
     * for a bundle that needs more memory than the phone has.
     */
    fun start(mobileData: Boolean = false, size: VoiceSize? = null) {
        val list = store.lists.newest() ?: return
        val asked = store.installation.changing {
            val unfinished = store.downloads.request?.takeIf { it.current(list) }
            val installed = installed()
            val wanted = size ?: installed?.size ?: recommended()
            val bundle = (if (size == null) unfinished?.bundle else null) ?: wanted?.let { list.bundleFor(Build.SOC_MODEL, it) }
            if (bundle == null || memoryMb() < list.bundles.getValue(bundle).minRamMb) return@changing false
            store.downloads.request = unfinished?.takeIf { it.bundle == bundle }?.copy(mobileData = mobileData, paused = false)
                ?: DownloadRequest(bundle, mobileData, paused = false,
                    languages = if (wanted == VoiceSize.STANDARD) installed?.languages.orEmpty() else emptyList())
            store.downloads.status = store.downloads.status.copy(state = DownloadStatus.State.WAITING, problem = null)
            true
        }
        if (asked) schedule(context, mobileData)
    }

    /**
     * Downloads the speech model for this [language] and adds it to what is installed, which must be the
     * Standard bundle: only the translator uses it. Does nothing while something else is asked for.
     */
    fun addLanguage(language: String, mobileData: Boolean) {
        val list = store.lists.newest() ?: return
        val choice = languages().firstOrNull { it.language == language } ?: return
        if (!choice.fitsMemory) return
        val asked = store.installation.changing {
            val installed = installed()
            if (store.downloads.request != null || installed == null) return@changing false
            store.downloads.request = LanguageChoice.request(list, installed, language, mobileData)
            store.downloads.status = DownloadStatus(DownloadStatus.State.WAITING)
            true
        }
        if (asked) schedule(context, mobileData)
    }

    /** Stops using the model for this [language] at once and deletes it. */
    fun removeLanguage(language: String) {
        if (store.downloads.request == null) store.installation.remove(language)
    }

    /** The languages that can be added to what is installed, or already were. None without the Standard bundle. */
    fun languages(): List<LanguageChoice> {
        val list = store.lists.newest() ?: return emptyList()
        if (installed()?.size != VoiceSize.STANDARD) return emptyList()
        val memory = memoryMb()
        return list.languages.map { (tag, language) ->
            val files = list.filesOf(listOf(language.model))
            LanguageChoice(tag, files.sumOf { it.size }, store.installation.missing(files), memory >= language.minRamMb)
        }
    }

    /**
     * Continues what was asked for if Android dropped it, as after a force stop, or if its process
     * died: Android restarts it only when something else changes, such as the network. Call it
     * while a screen that shows the download is visible.
     */
    fun resumeIfDropped() {
        val request = store.downloads.request ?: return
        if (request.paused) return
        val dropped = when (store.downloads.status.state) {
            DownloadStatus.State.WAITING -> !scheduled()
            DownloadStatus.State.DOWNLOADING -> !scheduled() || silent()
            else -> false
        }
        if (dropped) {
            store.downloads.status = store.downloads.status.copy(state = DownloadStatus.State.WAITING)
            schedule(context, request.mobileData)
        }
    }

    private fun silent() = store.downloads.silentFor() > SILENT_MS

    fun pause() {
        store.installation.changing { store.downloads.request = store.downloads.request?.copy(paused = true) }
        scheduler.cancel(JOB_ID)
    }

    /** Forgets the download and deletes its files. The installed models stay as they are. */
    fun cancel() {
        store.installation.changing {
            store.downloads.request = null
            store.downloads.status = DownloadStatus(DownloadStatus.State.IDLE)
        }
        scheduler.cancel(JOB_ID)
        store.installation.clean()
    }

    fun installed(): InstalledBundle? = store.installation.current()

    /** What is asked for and not done yet, or null. */
    fun asked(): Asked? = store.downloads.request?.let { Asked(it.mobileData, it.replacement != null && it.languages.isEmpty(), it.adding) }

    /** [isReplacement]: for a model that failed its self-test. [adding]: the language of [addLanguage]. */
    data class Asked(val mobileData: Boolean, val isReplacement: Boolean, val adding: String? = null)

    fun storage(): Storage = store.installation.storage()

    /** Stops using the installed models at once. Their files go as soon as nothing has them open. */
    fun delete() {
        scheduler.cancel(JOB_ID)
        store.installation.delete()
    }

    /** Goes on with speech to text only, at once and offline, and deletes the cleanup model. */
    fun changeToLite() {
        val list = store.lists.newest() ?: return
        val lite = list.bundleFor(Build.SOC_MODEL, VoiceSize.LITE) ?: return
        scheduler.cancel(JOB_ID)
        store.installation.reduce(lite, list.bundles.getValue(lite).models.map { list.models.getValue(it).role.name.lowercase() }.toSet())
    }

    /** The bundles the newest list has for this phone, the largest first. */
    fun choices(): List<VoiceChoice> {
        val list = store.lists.newest() ?: return emptyList()
        val memory = memoryMb()
        return VoiceSize.entries.mapNotNull { size ->
            val bundle = list.bundleFor(Build.SOC_MODEL, size) ?: return@mapNotNull null
            val files = list.filesOf(bundle)
            VoiceChoice(size, files.sumOf { it.size }, store.installation.missing(files), memory >= list.bundles.getValue(bundle).minRamMb)
        }
    }

    private fun recommended() = VoiceChoices.recommended(choices(), storage().free)

    /**
     * What [start] would bring: the version and how many bytes are still to download. Null when
     * the installed models are the newest this phone knows of, or the phone is not [supported]. It
     * never downloads by itself. A newer list with the same files for this phone is no update.
     */
    fun available(): Available? {
        val newest = store.lists.newest() ?: return null
        if (!supported()) return null
        val installed = installed()
        if (installed != null && installed.version >= newest.version) return null
        val bundle = (installed?.size ?: recommended())?.let { newest.bundleFor(Build.SOC_MODEL, it) } ?: return null
        if (installed != null && newest.matches(installed, bundle)) return null
        return Available(newest.version, store.installation.missing(newest.filesOf(bundle, installed?.languages.orEmpty())), isUpdate = installed != null)
    }

    /** Whether the phone has the memory for any of the bundles. If not, FlowType is for typing only. */
    fun supported(): Boolean = choices().any { it.fitsMemory }

    private fun memoryMb(): Long {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        return memory.totalMem / (1024 * 1024)
    }

    /**
     * Another model for one that failed its self-test everywhere, and what is still to download
     * for it. Null when there is none, or while something else is asked for. It never downloads
     * by itself: Google Play wants the user asked first, with the size.
     */
    fun replacement(): Replacement? {
        if (store.downloads.request != null) return null
        val list = store.lists.newest() ?: return null
        val models = store.tests.replacement(list) ?: return null
        return Replacement(store.installation.missing(list.filesOf(models)))
    }

    data class Replacement(val bytes: Long)

    /** Fetches [replacement] in place of the installed models, when the user asks. It never replaces another request of theirs. */
    fun startReplacement(mobileData: Boolean) {
        val installed = installed() ?: return
        val list = store.lists.newest() ?: return
        val models = store.tests.replacement(list) ?: return
        val asked = store.installation.changing {
            if (store.downloads.request != null) return@changing false
            store.downloads.request = DownloadRequest(installed.bundle, mobileData, paused = false,
                DownloadRequest.Replacement(list.version, models))
            store.downloads.status = DownloadStatus(DownloadStatus.State.WAITING)
            true
        }
        if (asked) schedule(context, mobileData)
    }

    data class Available(val version: Int, val bytes: Long, val isUpdate: Boolean)

    /** Whether this FlowType knows where to look for newer lists. */
    val canCheck: Boolean get() = context.getString(R.string.models_list_url).isNotEmpty()

    fun lastCheck(): UpdateCheck = store.downloads.check

    /** Looks for a newer list, when the user asks. The answer shows in [lastCheck] and [available]. */
    fun checkForUpdate() {
        if (!canCheck) return
        store.downloads.check = UpdateCheck.RUNNING
        val job = JobInfo.Builder(CHECK_JOB_ID, ComponentName(context, UpdateJob::class.java))
            .setRequiredNetwork(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build())
            .setExpedited(true)
        if (scheduler.schedule(job.build()) != JobScheduler.RESULT_SUCCESS) store.downloads.check = UpdateCheck.FAILED
    }

    private fun scheduled() = scheduler.getPendingJob(JOB_ID) != null

    companion object {
        /** The settings, which this module cannot see; their tests check the name. */
        const val SETTINGS_CLASS = "dev.flowtype.settings.FlowSettingsActivity"

        /** An extra of the notification's intent to the settings: open the page about the models. */
        const val EXTRA_OPEN_PAGE = "dev.flowtype.models.OPEN_PAGE"

        internal const val JOB_ID = 1
        internal const val CHECK_JOB_ID = 2
        /** A running download reports each second, unless its server is silent (up to 20 s). */
        private const val SILENT_MS = 25_000L

        internal fun schedule(context: Context, mobileData: Boolean) {
            val network = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                // The default asks for a network that is not a VPN, which would go around one that is on.
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            if (!mobileData) network.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, DownloadJob::class.java))
                .setRequiredNetwork(network.build())
                .setExtras(PersistableBundle())
                .setPersisted(true) // continues after the phone restarts
            // Android 14 and later: a transfer the user started may run for as long as it needs.
            // Before that, a job is stopped after about 10 minutes and continues in the next one.
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                job.setUserInitiated(true)
                if (scheduler.schedule(job.build()) == JobScheduler.RESULT_SUCCESS) return
                job.setUserInitiated(false) // refused, as when no screen is visible: an ordinary job
            }
            scheduler.schedule(job.build())
        }
    }
}
