package dev.flowtype.models

import android.content.Context
import android.content.res.AssetManager
import android.os.Build
import java.io.File
import java.io.IOException

/**
 * Where models live: the app's private storage, which Android encrypts with the screen lock and
 * the app keeps out of backups.
 */
internal class ModelStore(private val context: Context) {
    private val root = File(context.filesDir, "models")
    val installation = Installation(root, prepared = File(context.cacheDir, VoiceModels.CACHE_FOLDER))
    val downloads get() = installation.downloads
    private val app = context.packageManager.getPackageInfo(context.packageName, 0)
    val tests = SelfTests(installation, File(root, "selftest.json"), "${Build.FINGERPRINT} ${app.longVersionCode} ${app.lastUpdateTime}")
    val lists by lazy {
        val version = app.longVersionCode.toInt()
        val key = asset("manifest-key.pem")?.let { SignedManifest.publicKey(it.toString(Charsets.US_ASCII)) }
        val bytes = asset("manifest.json")
        val signature = asset("manifest.json.sig")
        val shipped = if (bytes != null && signature != null) SignedManifest(bytes, signature) else null
        ModelLists(File(root, "list"), shipped, key, version)
    }

    private fun asset(name: String): ByteArray? = try {
        context.assets.open("models/$name", AssetManager.ACCESS_BUFFER).use { it.readBytes() }
    } catch (e: IOException) {
        null
    }
}
