package dev.flowtype.models

import dev.flowtype.models.ModelManifest.Backend
import dev.flowtype.models.ModelManifest.Role
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A bundle like the real one: speech on the CPU with a fallback model, cleanup on the GPU or CPU. */
internal object VoiceExample {
    private fun hash(id: String) = id.padEnd(64, '0')

    fun manifest(version: Int = 1): ModelManifest {
        fun model(role: Role, file: String, vararg backends: Backend) =
            ModelManifest.Model(file, role, "engine", backends.toList(), mapOf("$file.bin" to file), "MIT", "A")
        return ModelManifest(
            version, 1,
            listOf("aa", "bb", "cc", "dd").associateWith { ModelManifest.ModelFile("https://example.org/$it", 2, hash(it)) },
            mapOf("parakeet" to model(Role.SPEECH, "aa", Backend.CPU), "phonon" to model(Role.SPEECH, "bb", Backend.CPU),
                "gemma" to model(Role.CLEANUP, "cc", Backend.GPU, Backend.CPU), "chinese" to model(Role.SPEECH, "dd", Backend.CPU)),
            mapOf("default" to ModelManifest.Bundle(listOf("parakeet", "gemma"), listOf("phonon"), 7000),
                "lite" to ModelManifest.Bundle(listOf("parakeet"), listOf("phonon"), 5000)),
            mapOf("zh" to ModelManifest.Language("chinese", 10000)),
        )
    }

    fun install(root: File, models: List<String> = listOf("parakeet", "gemma")) {
        val installation = Installation(root)
        installation.files.mkdirs()
        for (id in models) File(installation.files, manifest().files.getValue(manifest().models.getValue(id).files.values.single()).sha256).writeText("ok")
        check(installation.install(manifest(), "default", models))
        installation.clean()
    }

    fun tests(root: File, system: String = "android 1") = SelfTests(Installation(root), File(root, "selftest.json"), system)

    /** Runs the self-tests with these outcomes ("works", "wrong", "error", "crash" or "hang"); the rest work. */
    fun run(root: File, outcomes: Map<String, String>, pid: Int = 1, limitMs: Long = 60_000, log: (String) -> Unit = {}) {
        tests(root).recover { false }
        tests(root).run(pid, limitMs, die = { Runtime.getRuntime().halt(8) }) { model, backend ->
            val name = "${model.id}/$backend"
            log(name)
            when (outcomes[name]) {
                "wrong" -> false
                "error" -> error("does not load")
                "out of memory" -> throw OutOfMemoryError()
                "crash" -> { Runtime.getRuntime().halt(9); false }
                "hang" -> { Thread.sleep(60_000); false }
                else -> true
            }
        }
    }
}

/** A process of its own for the self-tests, which a crash or hang ends. */
internal object TestedProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        val outcomes = args.drop(1).associate { it.substringBefore("=") to it.substringAfter("=") }
        VoiceExample.run(File(args[0]), outcomes, ProcessHandle.current().pid().toInt(), limitMs = 700)
    }
}

class SelfTestsTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var root: File
    private val record get() = VoiceExample.tests(root).record
    private val installed get() = Installation(root).current()!!.models
    private fun working() = installed.associate { it.id to record.working(it) }

    @Before
    fun install() {
        root = temporary.newFolder()
        VoiceExample.install(root)
    }

    private fun run(vararg outcomes: Pair<String, String>): List<String> {
        val tried = mutableListOf<String>()
        VoiceExample.run(root, outcomes.toMap()) { tried += it }
        return tried
    }

    @Test
    fun usesTheFirstBackendThatWorks() {
        assertTrue(VoiceExample.tests(root).needed())
        assertEquals("the CPU is not tried when the GPU works", listOf("parakeet/cpu", "gemma/gpu"), run())
        assertEquals(mapOf("parakeet" to "cpu", "gemma" to "gpu"), working())
        assertFalse(VoiceExample.tests(root).needed())
        assertEquals("remembered", emptyList<String>(), run())
    }

    @Test
    fun wrongOutputAndErrorsFallBack() {
        for (failure in listOf("wrong", "error", "out of memory")) {
            install()
            assertEquals(listOf("parakeet/cpu", "gemma/gpu", "gemma/cpu"), run("gemma/gpu" to failure))
            assertEquals(mapOf("parakeet" to "cpu", "gemma" to "cpu"), working())
        }
    }

    /** Starts processes until one ends by itself, as Android's job service would. */
    private fun runProcesses(vararg outcomes: String): List<Int> {
        val exits = mutableListOf<Int>()
        do {
            val process = ProcessBuilder(File(System.getProperty("java.home"), "bin/java").path, "-XX:TieredStopAtLevel=1",
                "-cp", System.getProperty("java.class.path"), TestedProcess::class.java.name, root.path, *outcomes)
                .redirectErrorStream(true).start()
            process.inputStream.readBytes()
            assertTrue(process.waitFor(20, TimeUnit.SECONDS))
            exits += process.exitValue()
        } while (exits.last() != 0 && exits.size < 10)
        return exits
    }

    @Test
    fun aHangEndsTheProcessAndTheNextOneGoesOn() {
        assertEquals(listOf(8, 0), runProcesses("gemma/gpu=hang"))
        assertEquals(mapOf("parakeet" to "cpu", "gemma" to "cpu"), working())
        assertTrue(record.results.values.contains(Outcome.HUNG))
    }

    @Test
    fun aProcessThatKeepsDyingGetsThreeTries() {
        // Without word from Android that these were crashes, each might be chance.
        assertEquals(listOf(9, 9, 9, 0), runProcesses("gemma/gpu=crash"))
        assertEquals(mapOf("parakeet" to "cpu", "gemma" to "cpu"), working())
        assertTrue(record.results.values.contains(Outcome.INTERRUPTED))
    }

    @Test
    fun aKnownCrashCountsAtOnce() {
        val left = Attempt(installed[1], "gpu")
        val before = TestRecord("s").begin(left, pid = 77)
        assertEquals("cpu", before.recover { it == 77 }.next(listOf(installed[1]))!!.backend)
        assertEquals("another process's crash says nothing", before, before.recover { it == 78 })
        assertEquals(2, before.begin(left, 78).running!!.tries)
        assertEquals("another attempt starts at one", 1, before.begin(Attempt(installed[0], "cpu"), 78).running!!.tries)
    }

    @Test
    fun everythingFailingEnds() {
        run("parakeet/cpu" to "wrong", "gemma/gpu" to "wrong", "gemma/cpu" to "error")
        assertEquals(mapOf("parakeet" to null, "gemma" to null), working())
        assertTrue(installed.all(record::failed))
        assertEquals(emptyList<String>(), run())
    }

    @Test
    fun replacesASpeechModelThatFails() {
        val tests = VoiceExample.tests(root)
        assertNull("not tested yet", tests.replacement(VoiceExample.manifest()))
        run("parakeet/cpu" to "wrong")
        assertEquals(listOf("phonon", "gemma"), tests.replacement(VoiceExample.manifest()))
        val newer = VoiceExample.manifest(2)
        val changed = newer.copy(files = newer.files + ("cc" to newer.files.getValue("cc").copy(sha256 = "d".repeat(64))))
        assertNull("a newer version with other files is an update, which the user decides on", tests.replacement(changed))
        VoiceExample.install(root, listOf("phonon", "gemma"))
        assertEquals("gemma is not tested again", listOf("phonon/cpu"), run())
        assertNull(tests.replacement(VoiceExample.manifest()))
    }

    @Test
    fun aReplacementThatWorkedIsUsedAgain() {
        run("parakeet/cpu" to "wrong")
        VoiceExample.install(root, listOf("phonon", "gemma"))
        run()
        VoiceExample.install(root) // as an update does, which brings the list's first choices
        val tests = VoiceExample.tests(root)
        assertFalse("all of it is known", tests.needed())
        assertEquals(listOf("phonon", "gemma"), tests.replacement(VoiceExample.manifest()))
    }

    @Test
    fun nothingLeftToReplaceWith() {
        run("parakeet/cpu" to "wrong", "gemma/gpu" to "wrong", "gemma/cpu" to "wrong")
        VoiceExample.install(root, listOf("phonon", "gemma"))
        run("phonon/cpu" to "wrong")
        assertNull("no going round in circles", VoiceExample.tests(root).replacement(VoiceExample.manifest()))
    }

    @Test
    fun anAndroidOrAppUpdateTestsAgain() {
        run("gemma/gpu" to "wrong")
        assertFalse(VoiceExample.tests(root).needed())
        val updated = VoiceExample.tests(root, "android 2")
        assertTrue(updated.needed())
        assertEquals("the GPU gets another chance", "gpu", updated.record.next(installed.drop(1))!!.backend)
        VoiceExample.tests(root).reset()
        assertTrue("when the user asks", VoiceExample.tests(root).needed())
    }

    @Test
    fun aDamagedRecordOnlyMeansTestingAgain() {
        run()
        for (text in listOf("", "{", "{\"system\":\"android 1\"}", "{\"system\":\"android 1\",\"results\":{\"a\":\"GREAT\"}}")) {
            File(root, "selftest.json").writeText(text)
            assertTrue(text, VoiceExample.tests(root).needed())
        }
    }

    /** The keyboard shows the mic key only when a speech model works here (Phase 3 task 4). */
    @Test
    fun dictationIsReadyOnlyWithAWorkingSpeechModel() {
        fun ready(system: String = "android 1") = SpeechReadiness.ready(Installation(root), VoiceExample.tests(root, system))
        assertFalse("not tested yet", ready())
        run("parakeet/cpu" to "wrong", "phonon/cpu" to "wrong")
        assertFalse("the speech model failed", ready())
        install()
        File(root, "selftest.json").delete()
        run("gemma/gpu" to "wrong", "gemma/cpu" to "wrong")
        assertTrue("cleanup failing doesn't stop dictation", ready())
        assertFalse("after an Android or app update, until tested again", ready("android 2"))
        Installation(root).delete()
        assertFalse("deleted", ready())
    }

    @Test
    fun nothingInstalledIsNothingToTest() {
        Installation(root).delete()
        assertFalse(VoiceExample.tests(root).needed())
        assertEquals(emptyList<String>(), run())
    }

    @Test
    fun aReplacementRequestIsKeptAndTiedToItsVersion() {
        val downloads = Installation(root).downloads
        val request = DownloadRequest("default", mobileData = false, paused = false, DownloadRequest.Replacement(1, listOf("phonon", "gemma")))
        downloads.request = request
        assertEquals(request, downloads.request)
        assertEquals(listOf("phonon", "gemma"), request.models(VoiceExample.manifest()))
        assertNull(request.models(VoiceExample.manifest(2)))
        assertFalse(request.current(VoiceExample.manifest(2)))
        assertNull(request.copy(replacement = DownloadRequest.Replacement(1, listOf("gone"))).models(VoiceExample.manifest()))
        val plain = DownloadRequest("default", mobileData = true, paused = true)
        downloads.request = plain
        assertEquals(plain, downloads.request)
        assertEquals(listOf("parakeet", "gemma"), plain.models(VoiceExample.manifest(2)))
    }

    @Test
    fun aChipCanHaveItsOwnBundle() {
        val manifest = VoiceExample.manifest()
        assertEquals("default", manifest.bundleFor("SM8750"))
        assertEquals("sm8750", manifest.copy(bundles = manifest.bundles + ("sm8750" to manifest.bundles.getValue("default"))).bundleFor("SM8750"))
    }

    @Test
    fun liteGoesByItsOwnNameAndCanBeMadeForAChip() {
        val manifest = VoiceExample.manifest()
        assertEquals("lite", manifest.bundleFor("SM8750", VoiceSize.LITE))
        val own = manifest.copy(bundles = manifest.bundles + ("sm8750-lite" to manifest.bundles.getValue("lite")))
        assertEquals("sm8750-lite", own.bundleFor("SM8750", VoiceSize.LITE))
        assertNull("an older list", manifest.copy(bundles = manifest.bundles - "lite").bundleFor("SM8750", VoiceSize.LITE))
        assertEquals(VoiceSize.LITE, InstalledBundle(1, "sm8750-lite", emptyList()).size)
        assertEquals(VoiceSize.STANDARD, InstalledBundle(1, "sm8750", emptyList()).size)
    }

    @Test
    fun changingToLiteKeepsSpeechAndDeletesTheRestWithoutADownload() {
        run()
        val installation = Installation(root)
        installation.downloads.request = DownloadRequest("default", mobileData = false, paused = true)
        assertTrue(installation.reduce("lite", setOf("speech")))
        val lite = installation.current()!!
        assertEquals(listOf("parakeet"), lite.models.map { it.id })
        assertEquals(VoiceSize.LITE, lite.size)
        assertNull(installation.downloads.request)
        assertEquals("only speech's file is left", 1, installation.files.listFiles()!!.size)
        val tests = VoiceExample.tests(root)
        assertFalse("nothing to test again", tests.needed())
        assertTrue(SpeechReadiness.ready(installation, tests))
        assertFalse("so dictation doesn't wait for it", SpeechReadiness.ready(installation, tests, "cleanup"))
        assertTrue(VoiceExample.manifest().matches(lite, "lite"))
        // And back up, once the other file is here again.
        VoiceExample.install(root)
        assertEquals(VoiceSize.STANDARD, installation.current()!!.size)
        assertTrue(SpeechReadiness.ready(installation, VoiceExample.tests(root), "cleanup"))
    }

    @Test
    fun changingToLiteKeepsAReplacedSpeechModel() {
        VoiceExample.install(root, listOf("phonon", "gemma"))
        assertTrue(Installation(root).reduce("lite", setOf("speech")))
        assertEquals(listOf("phonon"), Installation(root).current()!!.models.map { it.id })
        Installation(root).delete()
        assertFalse(Installation(root).reduce("lite", setOf("speech")))
    }

    @Test
    fun aModelInUseSurvivesTheChangeToLite() {
        val lease = Installation(root).lease()!!
        assertTrue(Installation(root).reduce("lite", setOf("speech")))
        assertTrue("still open", lease.bundle.models.all { it.files.values.all(File::exists) })
        lease.close()
        assertEquals(1, Installation(root).files.listFiles()!!.size)
    }

    @Test
    fun aNewerListWithTheSameFilesIsTheSameBundle() {
        val installed = Installation(root).current()!!
        val newer = VoiceExample.manifest(2)
        assertTrue(newer.matches(installed, "default"))
        assertFalse(newer.matches(installed, "lite"))
        assertFalse(newer.copy(files = newer.files + ("cc" to newer.files.getValue("bb"))).matches(installed, "default"))
        assertFalse(newer.matches(installed, "gone"))
        run("parakeet/cpu" to "wrong")
        assertEquals("replacements still work", listOf("phonon", "gemma"), VoiceExample.tests(root).replacement(newer))
    }

    @Test
    fun theLargestBundleThatFitsIsRecommended() {
        fun choices(standard: Boolean, lite: Boolean) = listOf(
            VoiceChoice(VoiceSize.STANDARD, 3100, 3100, standard), VoiceChoice(VoiceSize.LITE, 600, 600, lite))
        assertEquals(VoiceSize.STANDARD, VoiceChoices.recommended(choices(true, true), free = 4100, spare = 1000))
        assertEquals("too little room", VoiceSize.LITE, VoiceChoices.recommended(choices(true, true), free = 4099, spare = 1000))
        assertEquals("too little memory", VoiceSize.LITE, VoiceChoices.recommended(choices(false, true), free = 9000, spare = 1000))
        assertEquals("no room at all: the smaller, and it says so", VoiceSize.LITE, VoiceChoices.recommended(choices(true, true), free = 10, spare = 1000))
        assertNull(VoiceChoices.recommended(choices(false, false), free = 9000))
        assertNull(VoiceChoices.recommended(emptyList(), free = 9000))
    }

    private val withChinese = listOf("parakeet", "gemma", "chinese")

    @Test
    fun anAddedLanguageIsNeverUsedForEnglish() {
        VoiceExample.install(root, withChinese)
        // Parakeet fails, so the only speech model that works is the one for Chinese.
        VoiceExample.run(root, mapOf("parakeet/cpu" to "wrong"))
        val installation = Installation(root)
        val tests = VoiceExample.tests(root)
        assertFalse(SpeechReadiness.ready(installation, tests))
        assertTrue(SpeechReadiness.ready(installation, tests, InstalledModel.speechFor("zh")))
        assertEquals(listOf("zh"), installation.current()!!.languages)
        assertEquals("the replacement keeps Chinese", listOf("phonon", "gemma", "chinese"), tests.replacement(VoiceExample.manifest()))
    }

    @Test
    fun aLanguageThatFailsDisturbsNothing() {
        VoiceExample.install(root, withChinese)
        VoiceExample.run(root, mapOf("chinese/cpu" to "wrong"))
        val installation = Installation(root)
        val tests = VoiceExample.tests(root)
        assertTrue(SpeechReadiness.ready(installation, tests))
        assertFalse(SpeechReadiness.ready(installation, tests, InstalledModel.speechFor("zh")))
        assertNull("nothing takes its place", tests.replacement(VoiceExample.manifest()))
    }

    @Test
    fun addingALanguageKeepsWhatIsInstalled() {
        val list = VoiceExample.manifest(2)
        // Phonon took Parakeet's place here, and stays.
        VoiceExample.install(root, listOf("phonon", "gemma"))
        val installation = Installation(root)
        val request = LanguageChoice.request(list, installation.current()!!, "zh", mobileData = true)
        installation.downloads.request = request
        assertEquals(request, installation.downloads.request)
        assertEquals("zh", request.adding)
        assertEquals(listOf("phonon", "gemma", "chinese"), request.models(list))
        assertEquals("only what is new counts as the download", listOf("https://example.org/dd"),
            installation.notYetIn(request, list.filesOf(request.models(list)!!)).map { it.url })
        val update = DownloadRequest("default", mobileData = false, paused = false, languages = listOf("zh", "gone"))
        assertNull(update.adding)
        assertEquals("an update brings it along", withChinese, update.models(list))
        assertEquals(3, installation.notYetIn(update, list.filesOf(update.models(list)!!)).size)
        val old = installation.current()!!.let { it.copy(models = it.models.map { m -> m.copy(id = "old") }) }
        assertEquals("a bundle the list no longer has is updated too", withChinese, LanguageChoice.request(list, old, "zh", true).models(list))
    }

    @Test
    fun removingALanguageLeavesTheRest() {
        VoiceExample.install(root, withChinese)
        run()
        val installation = Installation(root)
        assertTrue(installation.remove("zh"))
        assertEquals(listOf("parakeet", "gemma"), installation.current()!!.models.map { it.id })
        assertEquals("default", installation.current()!!.bundle)
        assertEquals(2, installation.files.listFiles()!!.size)
        assertFalse("nothing to test again", VoiceExample.tests(root).needed())
        assertFalse(installation.remove("zh"))
    }

    @Test
    fun liteHasNoAddedLanguages() {
        VoiceExample.install(root, withChinese)
        assertTrue(Installation(root).reduce("lite", setOf("speech")))
        assertEquals(listOf("parakeet"), Installation(root).current()!!.models.map { it.id })
    }

    @Test
    fun anAddedLanguageIsNoUpdate() {
        VoiceExample.install(root, withChinese)
        val installed = Installation(root).current()!!
        val newer = VoiceExample.manifest(2)
        assertTrue(newer.matches(installed, "default"))
        assertFalse("its model was changed", newer.copy(files = newer.files + ("dd" to newer.files.getValue("aa"))).matches(installed, "default"))
        assertFalse("it was taken off the list", newer.copy(languages = emptyMap()).matches(installed, "default"))
    }
}
