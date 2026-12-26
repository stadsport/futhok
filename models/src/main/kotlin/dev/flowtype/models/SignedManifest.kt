package dev.flowtype.models

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * A manifest's exact bytes and their signature (ECDSA on P-256 with SHA-256, as `openssl dgst
 * -sha256 -sign` writes it, in Base64). Nothing in the bytes is read before the signature holds.
 */
internal class SignedManifest(val bytes: ByteArray, val signature: ByteArray) {

    /** The manifest, or [BadManifest] when [key] did not sign it or it breaks a rule. */
    fun open(key: PublicKey): ModelManifest {
        if (bytes.size > ModelManifest.MAX_BYTES) throw BadManifest("too large")
        val valid = try {
            val der = Base64.getMimeDecoder().decode(signature)
            Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(bytes); verify(der) }
        } catch (e: GeneralSecurityException) {
            false
        } catch (e: IllegalArgumentException) {
            false // not Base64
        }
        if (!valid) throw BadManifest("the signature does not match")
        return ModelManifest.parse(bytes)
    }

    companion object {
        /** Reads the public key FlowType ships, a PEM file. */
        fun publicKey(pem: String): PublicKey {
            val body = pem.lines().filterNot { it.startsWith("-----") }.joinToString("")
            return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(body)))
        }
    }
}

/** Which manifest to use. */
internal object ManifestChoice {
    sealed interface Result {
        /** Newer than the current one, and usable. */
        data class Use(val manifest: ModelManifest) : Result
        /** The current manifest stays; it is the same or newer. */
        data object Keep : Result
        /** Newer, but made for a newer FlowType. */
        data object NeedsNewerApp : Result
        data class Rejected(val why: String) : Result
    }

    /** Whether [offered] should replace [current]. A bad or older manifest never does. */
    fun consider(offered: SignedManifest, key: PublicKey, current: ModelManifest?, appVersion: Int): Result {
        val manifest = try {
            offered.open(key)
        } catch (e: BadManifest) {
            return Result.Rejected(e.message.orEmpty())
        }
        return when {
            current != null && manifest.version <= current.version -> Result.Keep
            manifest.minAppVersion > appVersion -> Result.NeedsNewerApp
            else -> Result.Use(manifest)
        }
    }
}
