package dev.flowtype.models

import dev.flowtype.models.ManifestChoice.Result
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelManifestTest {
    private fun newKey(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private val keys = newKey()
    private val good = """{"format": 1, "version": 3, "minAppVersion": 1,
        "files": {"f": {"url": "https://example.org/a/f.bin", "size": 5, "sha256": "${"ab".repeat(32)}"}},
        "models": {"m": {"name": "M", "role": "speech", "engine": "e", "backends": ["gpu", "cpu"],
            "files": {"f.bin": "f"}, "licence": "MIT", "attribution": "A"}},
        "bundles": {"default": {"models": ["m"], "fallbacks": [], "minRamMb": 7000}}}"""

    private fun sign(text: String, by: KeyPair = keys) = SignedManifest(text.toByteArray(),
        Signature.getInstance("SHA256withECDSA").run {
            initSign(by.private); update(text.toByteArray()); Base64.getEncoder().encode(sign())
        })

    private fun consider(signed: SignedManifest, current: ModelManifest? = null, appVersion: Int = 1) =
        ManifestChoice.consider(signed, keys.public, current, appVersion)

    @Test
    fun readsASignedManifest() {
        val manifest = sign(good).open(keys.public)
        assertEquals(3, manifest.version)
        assertEquals(5L, manifest.files.getValue("f").size)
        assertEquals(listOf(ModelManifest.Backend.GPU, ModelManifest.Backend.CPU), manifest.models.getValue("m").backends)
        assertEquals(Result.Use(manifest), consider(sign(good)))
    }

    @Test
    fun rejectsAChangedManifestAWrongKeyAndABadSignature() {
        val changed = SignedManifest(good.replace("example.org", "example.com").toByteArray(), sign(good).signature)
        val garbage = listOf("", "????", "AAAA").map { SignedManifest(good.toByteArray(), it.toByteArray()) }
        for (signed in garbage + changed + sign(good, by = newKey())) {
            assertEquals(Result.Rejected("the signature does not match"), consider(signed))
        }
    }

    @Test
    fun anOlderManifestNeverReplacesANewerOne() {
        val current = sign(good).open(keys.public)
        assertEquals(Result.Keep, consider(sign(good.replace("\"version\": 3", "\"version\": 2")), current))
        assertEquals(Result.Keep, consider(sign(good), current))
        val newer = consider(sign(good.replace("\"version\": 3", "\"version\": 4")), current)
        assertEquals(4, (newer as Result.Use).manifest.version)
    }

    @Test
    fun aManifestForANewerAppWaits() {
        val signed = sign(good.replace("\"minAppVersion\": 1", "\"minAppVersion\": 9"))
        assertEquals(Result.NeedsNewerApp, consider(signed, appVersion = 8))
        assertTrue(consider(signed, appVersion = 9) is Result.Use)
    }

    @Test
    fun rejectsAddressesThatAreNotPlainHttps() {
        for (url in listOf("http://example.org/f", "ftp://example.org/f", "file:///data/f", "example.org/f", "https:///f",
            "https://user:pass@example.org/f", "https://example.org/f#x", "https://exa mple.org/f")) {
            assertTrue(url, consider(sign(good.replace("https://example.org/a/f.bin", url))) is Result.Rejected)
        }
    }

    @Test
    fun rejectsBrokenRules() {
        val changes = listOf(
            "\"format\": 1" to "\"format\": 2",
            "\"version\": 3" to "\"version\": 0",
            "\"version\": 3" to "\"version\": \"3\"",
            "\"version\": 3," to "",
            "\"size\": 5" to "\"size\": 0",
            "\"size\": 5" to "\"size\": 5.5",
            "\"size\": 5" to "\"size\": 99999999999999",
            "ab".repeat(32) to "ab".repeat(31),
            "\"f.bin\": \"f\"" to "\"../f.bin\": \"f\"",
            "\"f.bin\": \"f\"" to "\".f\": \"f\"",
            "\"f.bin\": \"f\"" to "\"f.bin\": \"other\"",
            "\"speech\"" to "\"typing\"",
            "[\"gpu\", \"cpu\"]" to "[]",
            "[\"gpu\", \"cpu\"]" to "[\"tpu\"]",
            "\"models\": [\"m\"]" to "\"models\": [\"n\"]",
            "\"fallbacks\": []" to "\"fallbacks\": [\"n\"]",
            "{\"m\"" to "{\"../m\"",
        )
        for ((from, to) in changes) {
            assertTrue("$from is in the example", good.contains(from))
            assertThrows("$from -> $to", BadManifest::class.java) { sign(good.replace(from, to)).open(keys.public) }
        }
        assertThrows(BadManifest::class.java) { sign("not json").open(keys.public) }
        assertThrows(BadManifest::class.java) { sign(good + " ".repeat(ModelManifest.MAX_BYTES)).open(keys.public) }
    }

    @get:org.junit.Rule val temporary = org.junit.rules.TemporaryFolder()

    @Test
    fun keepsTheNewestList() {
        val saved = File(temporary.root, "list")
        fun version(n: Int, by: KeyPair = keys) = sign(good.replace("\"version\": 3", "\"version\": $n"), by)
        fun lists(shipped: Int) = ModelLists(saved, version(shipped), keys.public, 1)
        assertEquals(3, lists(3).newest()!!.version)
        assertTrue(lists(3).offer(version(5)) is Result.Use)
        assertEquals("kept for the next start", 5, lists(3).newest()!!.version)
        assertEquals(Result.Keep, lists(3).offer(version(4)))
        assertTrue(lists(3).offer(version(9, by = newKey())) is Result.Rejected)
        assertEquals(5, lists(3).newest()!!.version)
        assertEquals("an app update can ship a newer one", 6, lists(6).newest()!!.version)
        // A damaged or forged saved list falls back to the shipped one.
        val bytes = saved.readBytes()
        for (bad in listOf(bytes.copyOf(bytes.size - 1), bytes.copyOf(3), ByteArray(0), "\n".toByteArray())) {
            saved.writeBytes(bad)
            assertEquals(3, lists(3).newest()!!.version)
        }
        assertEquals(null, ModelLists(saved, null, keys.public, 1).newest())
        assertEquals(null, ModelLists(saved, version(3), null, 1).newest())
    }

    private val assets = File("src/main/assets/models")

    @Test
    fun theShippedManifestIsUsable() {
        val manifest = ModelManifest.parse(File(assets, "manifest.json").readBytes())
        val bundle = manifest.bundles.getValue("default")
        // One model for each role, and a fallback only for a role the bundle has.
        assertEquals(ModelManifest.Role.entries.toSet(), bundle.models.map { manifest.models.getValue(it).role }.toSet())
        assertEquals(ModelManifest.Role.entries.size, bundle.models.size)
        val lite = manifest.bundles.getValue("lite")
        assertEquals("Lite is Standard without the cleanup",
            bundle.models.filter { manifest.models.getValue(it).role == ModelManifest.Role.SPEECH }, lite.models)
        assertEquals(bundle.fallbacks, lite.fallbacks)
        assertTrue(lite.minRamMb < bundle.minRamMb)
        val used = manifest.models.values.flatMap { it.files.values }.toSet()
        assertEquals("every file belongs to a model", manifest.files.keys, used)
        for (file in manifest.files.values) {
            assertTrue(file.url, Regex("https://huggingface\\.co/[^/]+/[^/]+/resolve/[0-9a-f]{40}/.+").matches(file.url))
        }
    }

    @Test
    fun theShippedManifestIsSigned() {
        val key = File(assets, "manifest-key.pem")
        SignedManifest(File(assets, "manifest.json").readBytes(), File(assets, "manifest.json.sig").readBytes())
            .open(SignedManifest.publicKey(key.readText()))
    }

    @Test
    fun languagesAreOptionalAndHaveASpeechModelOfTheirOwn() {
        assertEquals(emptyMap<String, Any>(), sign(good).open(keys.public).languages)
        val second = good.replace(""""models": {""", """"models": {"z": {"name": "Z", "role": "speech", "engine": "e", "backends": ["cpu"],
            "files": {"z.bin": "f"}, "licence": "MIT", "attribution": "A"}, """)
        fun with(languages: String) = second.dropLast(1) + """, "languages": $languages}"""
        val zh = """{"model": "z", "minRamMb": 10000}"""
        val manifest = sign(with("""{"zh": $zh}""")).open(keys.public)
        assertEquals("speech:zh", manifest.roleOf("z"))
        assertEquals("speech", manifest.roleOf("m"))
        for (bad in listOf("""{"zh": {"model": "m", "minRamMb": 1}}""", """{"zh": {"model": "none", "minRamMb": 1}}""",
            """{"../x": $zh}""", """{"zh": $zh, "ja": $zh}""", """{"zh": {"model": "z"}}""")) {
            assertThrows(bad, BadManifest::class.java) { ModelManifest.parse(with(bad).toByteArray()) }
        }
    }
}
