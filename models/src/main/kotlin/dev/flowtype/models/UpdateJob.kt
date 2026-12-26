package dev.flowtype.models

import android.app.job.JobParameters
import android.app.job.JobService
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Fetches the newest signed list, a few kB, when the user asks. It downloads no models. */
internal class UpdateJob : JobService() {
    @Volatile private var web: Web? = null

    override fun onStartJob(params: JobParameters): Boolean {
        ModelsProcess.require()
        val network = params.network ?: return false
        val store = ModelStore(this)
        val address = getString(R.string.models_list_url)
        val current = Web({ url -> network.openConnection(url) as HttpURLConnection })
        web = current
        thread(name = "update") {
            store.downloads.check = check(current, address, store.lists)
            if (web === current) jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        web?.stop()
        web = null
        return false
    }

    companion object {
        fun check(web: Web, address: String, lists: ModelLists): UpdateCheck = try {
            val bytes = web.small(URL(address), ModelManifest.MAX_BYTES)
            val signature = web.small(URL("$address.sig"), 1024)
            when (lists.offer(SignedManifest(bytes, signature))) {
                is ManifestChoice.Result.Use, ManifestChoice.Result.Keep -> UpdateCheck.DONE
                ManifestChoice.Result.NeedsNewerApp -> UpdateCheck.NEEDS_NEWER_APP
                is ManifestChoice.Result.Rejected -> UpdateCheck.FAILED
            }
        } catch (e: Web.Failure) {
            UpdateCheck.FAILED
        } catch (e: Web.Stopped) {
            UpdateCheck.FAILED
        } catch (e: IOException) {
            UpdateCheck.FAILED
        }
    }
}
