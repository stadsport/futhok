package dev.flowtype.models

import java.io.File
import java.io.IOException
import java.security.PublicKey

/**
 * The signed lists this phone has: the one FlowType ships and the newest one fetched since, kept
 * in [saved] as its signature, an empty line and its exact bytes. Signatures are checked on every read.
 */
internal class ModelLists(
    private val saved: File,
    private val shipped: SignedManifest?,
    private val key: PublicKey?,
    private val appVersion: Int,
) {
    /** The newest list that is usable. */
    fun newest(): ModelManifest? {
        val key = key ?: return null
        val own = shipped?.let { ManifestChoice.consider(it, key, null, appVersion) as? ManifestChoice.Result.Use }?.manifest
        val later = readSaved()?.let { ManifestChoice.consider(it, key, own, appVersion) as? ManifestChoice.Result.Use }?.manifest
        return later ?: own
    }

    /** Keeps [offered] if it should replace the newest list. */
    fun offer(offered: SignedManifest): ManifestChoice.Result {
        val key = key ?: return ManifestChoice.Result.Rejected("no key")
        val result = ManifestChoice.consider(offered, key, newest(), appVersion)
        if (result is ManifestChoice.Result.Use) {
            val signature = offered.signature.toString(Charsets.US_ASCII).filterNot(Char::isWhitespace)
            Installation.replace(saved, "$signature\n\n".toByteArray(Charsets.US_ASCII) + offered.bytes)
        }
        return result
    }

    private fun readSaved(): SignedManifest? = try {
        val all = if (saved.exists()) saved.readBytes() else ByteArray(0)
        val end = all.indexOf('\n'.code.toByte())
        if (end <= 0 || end + 2 > all.size) null
        else SignedManifest(all.copyOfRange(end + 2, all.size), all.copyOfRange(0, end))
    } catch (e: IOException) {
        null
    }
}
