package dev.flowtype.models

import android.content.Context

/** The installed models, for the processes that use them. Reads only. */
object VoiceModels {
    /** Where the voice module keeps what it prepares from the models, in the app's cache. */
    const val CACHE_FOLDER = "voice"

    /**
     * Holds the installed models open, or returns null when there are none. Files stay in place
     * until the lease is closed, even if they are updated or deleted meanwhile; a process that
     * dies lets go too. Not for the main thread: it can wait for a moment.
     */
    fun open(context: Context): Lease? = ModelStore(context.applicationContext).let { store ->
        store.installation.lease()?.let { Lease(it, store.tests) }
    }

    class Lease internal constructor(private val lease: Installation.Lease, private val tests: SelfTests) : java.io.Closeable by lease {
        val bundle: InstalledBundle get() = lease.bundle

        /** The model for "speech", "cleanup" or an added language ([InstalledModel.speechFor]) that passed its self-test, or null if none did yet. */
        fun working(role: String): Working? = tests.record.working(bundle, role)
    }
}
