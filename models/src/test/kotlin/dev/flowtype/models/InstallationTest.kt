package dev.flowtype.models

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Two versions of a bundle: they share "tokens"; "speech" changes; version 2 adds "extra". */
internal object Example {
    private fun contents(version: Int) = buildMap {
        put("tokens", "the same in both".toByteArray())
        put("speech", ByteArray(5000) { (it * version).toByte() })
        if (version == 2) put("extra", ByteArray(300) { 7 })
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun manifest(version: Int): ModelManifest {
        val files = contents(version).mapValues { (id, bytes) ->
            ModelManifest.ModelFile("https://example.org/$id", bytes.size.toLong(), sha256(bytes))
        }
        val model = ModelManifest.Model("Speech", ModelManifest.Role.SPEECH, "engine", listOf(ModelManifest.Backend.CPU),
            files.keys.associateBy { "$it.bin" }, "MIT", "A")
        return ModelManifest(version, 1, files, mapOf("m" to model), mapOf("default" to ModelManifest.Bundle(listOf("m"), emptyList(), 0)))
    }

    /** Puts a version's files in place, as finished downloads. */
    fun download(root: File, version: Int, step: (String) -> Unit = {}) {
        val installation = Installation(root)
        installation.downloads.request = DownloadRequest("default", mobileData = false, paused = false)
        installation.files.mkdirs()
        for ((id, bytes) in contents(version)) {
            File(installation.files, manifest(version).files.getValue(id).sha256).writeBytes(bytes)
            step("downloaded a file")
        }
    }

    fun hashes(version: Int) = contents(version).values.map(::sha256).toSet()

    /** The version that is installed, after checking that every one of its files is right. */
    fun checkedVersion(root: File): Int? {
        val bundle = Installation(root).current() ?: return null
        val expected = contents(bundle.version)
        val files = bundle.models.single().files
        assertEquals(expected.keys.map { "$it.bin" }.toSet(), files.keys)
        for ((id, bytes) in expected) assertArrayEquals("$id of version ${bundle.version}", bytes, files.getValue("$id.bin").readBytes())
        return bundle.version
    }

    fun install(root: File, version: Int, step: (String) -> Unit = {}): Boolean {
        val installation = Installation(root, step)
        return installation.install(manifest(version), "default", listOf("m")).also { installation.clean() }
    }
}

/** Runs one change in a process of its own that dies, without any clean-up, at step number args[2]. */
internal object DyingProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        val root = File(args[1])
        var left = args[2].toInt()
        val step: (String) -> Unit = { if (left-- == 0) { println(it); Runtime.getRuntime().halt(9) } }
        when (args[0]) {
            "update" -> { Example.download(root, 2, step); Example.install(root, 2, step) }
            "delete" -> Installation(root, step).delete()
            "hold" -> { Installation(root).lease(); println("holding"); Thread.sleep(60_000) }
        }
    }
}

class InstallationTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var root: File
    private val installation get() = Installation(root)
    private fun present() = installation.files.list().orEmpty().toSet()

    @Before
    fun prepare() {
        root = temporary.newFolder()
    }

    private fun process(vararg args: String): Process = ProcessBuilder(
        File(System.getProperty("java.home"), "bin/java").path, "-Xshare:auto", "-XX:TieredStopAtLevel=1",
        "-cp", System.getProperty("java.class.path"), DyingProcess::class.java.name, *args,
    ).redirectErrorStream(true).start()

    private fun installVersion1() {
        Example.download(root, 1)
        assertTrue(Example.install(root, 1))
    }

    @Test
    fun installsUpdatesAndDeletes() {
        assertNull(installation.current())
        installVersion1()
        assertEquals(1, Example.checkedVersion(root))
        assertNull(installation.downloads.request)
        Example.download(root, 2)
        assertEquals("the old version stays in use", 1, Example.checkedVersion(root))
        assertTrue(Example.install(root, 2))
        assertEquals(2, Example.checkedVersion(root))
        assertEquals(Example.hashes(2), present())
        installation.delete()
        assertNull(installation.current())
        assertEquals(emptySet<String>(), present())
    }

    /** Kills a process at each step of a change, then lets another finish the job. */
    private fun killAtEveryStep(change: String, check: (File, String) -> Unit): List<String> {
        val steps = mutableListOf<String>()
        while (true) {
            root = temporary.newFolder()
            installVersion1()
            val process = process(change, root.path, steps.size.toString())
            val output = process.inputStream.bufferedReader().readText().trim()
            assertTrue(process.waitFor(20, TimeUnit.SECONDS))
            if (process.exitValue() == 0) return steps
            assertEquals(output, 9, process.exitValue())
            steps += output
            check(root, "killed at step ${steps.size}, $output")
        }
    }

    @Test
    fun aKilledUpdateLeavesTheOldBundleOrTheNewOne() {
        val versions = mutableListOf<Int?>()
        val steps = killAtEveryStep("update") { root, where ->
            versions += Example.checkedVersion(root)
            // The next run finishes the job from there.
            Example.download(root, 2)
            assertTrue(where, Example.install(root, 2))
            assertEquals(where, 2, Example.checkedVersion(root))
            assertEquals(where, Example.hashes(2), present())
        }
        val switch = steps.indexOf("after the switch")
        assertTrue("$steps", steps.containsAll(listOf("before the switch", "the new record is written", "deleted a file")))
        assertEquals(List(steps.size) { if (it < switch) 1 else 2 }, versions)
    }

    @Test
    fun aKilledDeleteLeavesNothingInUse() {
        val steps = killAtEveryStep("delete") { root, where ->
            assertNull(where, Installation(root).current())
            assertTrue(where, Installation(root).clean())
            assertEquals(where, emptySet<String>(), present())
        }
        assertEquals(listOf("the record is deleted", "deleted a file", "deleted a file"), steps)
    }

    @Test
    fun filesInUseStayUntilTheyAreClosed() {
        installVersion1()
        val lease = installation.lease()!!
        val second = installation.lease()!!
        Example.download(root, 2)
        assertTrue(Example.install(root, 2))
        assertEquals(1, lease.bundle.version)
        for (file in lease.bundle.models.single().files.values) assertTrue(file.exists())
        lease.close()
        lease.close()
        assertTrue("someone still has them open", present().containsAll(Example.hashes(1)))
        second.close()
        assertEquals(Example.hashes(2), present())
    }

    @Test
    fun filesInUseByAnotherProcessStay() {
        installVersion1()
        val holder = process("hold", root.path, "0")
        try {
            assertEquals("holding", holder.inputStream.bufferedReader().readLine())
            installation.delete()
            assertNull("no longer offered", installation.lease())
            assertEquals(Example.hashes(1), present())
        } finally {
            holder.destroyForcibly().waitFor()
        }
        assertTrue("a dead process lets go", installation.clean())
        assertEquals(emptySet<String>(), present())
    }

    @Test
    fun installsOnlyWhatIsCompleteAndStillWanted() {
        installVersion1()
        Example.download(root, 2)
        assertFalse(installation.install(Example.manifest(2), "default", listOf("m")) { false })
        val part = File(installation.files, Example.manifest(2).files.getValue("extra").sha256)
        part.writeBytes(ByteArray(299))
        assertFalse(Example.install(root, 2))
        part.delete()
        assertFalse(Example.install(root, 2))
        assertEquals(1, Example.checkedVersion(root))
        assertNotNull("still wanted", installation.downloads.request)
    }

    @Test
    fun cleaningWaitsForAWantedDownloadAndSparesUnreadableRecords() {
        installVersion1()
        Example.download(root, 2)
        assertFalse(installation.clean())
        assertTrue(present().containsAll(Example.hashes(1) + Example.hashes(2)))
        installation.downloads.request = null
        File(root, "installed.json").writeText("{\"format\":2}")
        assertFalse(installation.clean())
        assertTrue(present().containsAll(Example.hashes(1)))
    }

    @Test
    fun cleaningAlsoRemovesWhatWasPreparedFromOldFiles() {
        installVersion1()
        val prepared = temporary.newFolder()
        for (hash in Example.hashes(1) + Example.hashes(2)) File(prepared, "$hash.xnn").writeText("")
        val model = installation.current()!!.models.single().files.getValue("tokens.bin")
        Files.createSymbolicLink(File(prepared, "${model.name}.litertlm").toPath(), model.toPath())
        val installation = Installation(root, prepared = prepared)
        assertTrue(installation.clean())
        assertEquals(Example.hashes(1).map { "$it.xnn" }.toSet() + "${model.name}.litertlm", prepared.list()!!.toSet())
        installation.delete()
        assertEquals(emptyList<String>(), prepared.list()!!.toList())
    }

    @Test
    fun countsSpaceAndWhatIsMissing() {
        val prepared = temporary.newFolder()
        val installation = Installation(root, prepared = prepared)
        val wanted = Example.manifest(2).files.values.toList()
        assertEquals(wanted.sumOf { it.size }, installation.missing(wanted))
        installVersion1()
        val new = Example.manifest(2).files
        assertEquals("tokens are shared", new.getValue("speech").size + new.getValue("extra").size, installation.missing(wanted))
        File(installation.files, "${new.getValue("speech").sha256}.part").writeBytes(ByteArray(1000))
        assertEquals(new.getValue("speech").size + new.getValue("extra").size - 1000, installation.missing(wanted))

        File(prepared, "cache").writeBytes(ByteArray(70))
        Files.createSymbolicLink(File(prepared, "model.litertlm").toPath(), installation.files.listFiles()!!.first().toPath())
        val storage = installation.storage()
        assertEquals(Example.manifest(1).files.values.sumOf { it.size } + 1000, storage.models)
        assertEquals(70, storage.prepared)
        assertTrue(storage.free > 0)
    }

    @Test
    fun aMissingFileMeansNotInstalled() {
        installVersion1()
        installation.current()!!.models.single().files.values.first().delete()
        assertNull(installation.current())
        assertNull(installation.lease())
        Example.download(root, 1)
        assertTrue(Example.install(root, 1))
        assertEquals(1, Example.checkedVersion(root))
    }
}
