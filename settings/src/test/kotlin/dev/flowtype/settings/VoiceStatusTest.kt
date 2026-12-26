package dev.flowtype.settings

import dev.flowtype.models.DownloadStatus
import dev.flowtype.models.DownloadStatus.State
import dev.flowtype.models.InstalledBundle
import dev.flowtype.models.InstalledModel
import dev.flowtype.models.ModelDownloads
import dev.flowtype.models.Storage
import dev.flowtype.models.UpdateCheck
import dev.flowtype.models.VoiceChoice
import dev.flowtype.models.VoiceSize
import dev.flowtype.models.VoiceState
import dev.flowtype.models.Working
import dev.flowtype.settings.pages.VoiceStatus
import dev.flowtype.settings.pages.VoiceStatus.Step
import dev.flowtype.settings.pages.VoiceStatus.Translator
import dev.flowtype.settings.pages.VoiceStatus.Test as Tested
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceStatusTest {
    private val speech = InstalledModel("s", "Speech", "speech", "e", listOf("cpu"), emptyMap(), 10)
    private val cleanup = InstalledModel("c", "Cleanup", "cleanup", "e", listOf("gpu", "cpu"), emptyMap(), 20)
    private val bundle = InstalledBundle(1, "default", listOf(speech, cleanup))
    private val offer = ModelDownloads.Available(1, 3_000_000_000, isUpdate = false)

    private fun status(
        state: State = State.IDLE, supported: Boolean = true, available: ModelDownloads.Available? = offer,
        installed: InstalledBundle? = null, voice: VoiceState = VoiceState(VoiceState.Phase.NOT_INSTALLED),
        free: Long = 60_000_000_000, done: Long = 0, total: Long = 0,
    ) = VoiceStatus(supported, DownloadStatus(state, done, total), null, available, installed, voice, Storage(0, 0, free), UpdateCheck.NEVER)

    @Test
    fun offersOnlyWhatCanBeDownloaded() {
        assertEquals(Step.OFFER, status().step)
        assertEquals(Step.UNSUPPORTED, status(supported = false, available = null).step)
        assertEquals(Step.NO_LIST, status(available = null).step)
        assertEquals("deleted after a finished download", Step.OFFER, status(State.DONE).step)
        assertEquals(Step.READY, status(State.DONE, available = null, installed = bundle).step)
        assertEquals(Step.UPDATE, status(available = offer.copy(version = 2, isUpdate = true), installed = bundle).step)
        assertEquals("what is installed counts more", Step.READY, status(supported = false, available = null, installed = bundle).step)
    }

    @Test
    fun aDownloadShowsAlsoDuringAnUpdate() {
        for ((state, step) in mapOf(State.WAITING to Step.WAITING, State.DOWNLOADING to Step.DOWNLOADING,
            State.PAUSED to Step.PAUSED, State.FAILED to Step.FAILED)) {
            assertEquals(step, status(state).step)
            assertEquals(step, status(state, installed = bundle).step)
        }
    }

    @Test
    fun theTranslatorsCardSaysWhatItHas() {
        val works = Working(cleanup, "gpu")
        val lite = InstalledBundle(1, "lite", listOf(speech))
        assertEquals(Translator.MISSING, status().translator)
        assertEquals("Lite has no such model", Translator.MISSING, status(installed = lite).translator)
        assertEquals(Translator.TESTING, status(installed = bundle, voice = VoiceState(VoiceState.Phase.TESTING)).translator)
        assertEquals("the other model may still be in its test", Translator.READY,
            status(installed = bundle, voice = VoiceState(VoiceState.Phase.TESTING, null, works)).translator)
        assertEquals(Translator.BROKEN, status(installed = bundle, voice = VoiceState(VoiceState.Phase.TESTED)).translator)
        assertEquals(Translator.READY, status(installed = bundle, voice = VoiceState(VoiceState.Phase.TESTED, null, works)).translator)
        assertEquals(Translator.NO_MEMORY, status(supported = false, available = null).translator)
    }

    @Test
    fun homeSuggestsOnlyAnOffer() {
        assertTrue(status().suggest)
        assertFalse(status(supported = false, available = null).suggest)
        assertFalse(status(State.DOWNLOADING).suggest)
        assertFalse(status(State.DONE, available = null, installed = bundle).suggest)
        assertFalse(status(available = offer.copy(isUpdate = true), installed = bundle).suggest)
    }

    @Test
    fun needsRoomForTheFilesAndWhatIsPreparedFromThem() {
        assertTrue(status(free = 4_000_000_000).fits)
        assertFalse(status(free = 3_500_000_000).fits)
        assertTrue(status(available = null, free = 0).fits)
    }

    @Test
    fun progressIsKnownOnlyWithASize() {
        assertNull(status(State.DOWNLOADING).progress)
        assertEquals(0.5f, status(State.DOWNLOADING, done = 1_550_000_000, total = 3_100_000_000).progress!!, 0.001f)
        assertEquals(1f, status(State.DOWNLOADING, done = 11, total = 10).progress!!, 0f)
    }

    @Test
    fun eachModelShowsItsOwnResult() {
        val testing = status(installed = bundle, voice = VoiceState(VoiceState.Phase.TESTING, speech = Working(speech, "cpu")))
        assertEquals(Tested.WORKS to "cpu", testing.test(speech))
        assertEquals(Tested.WAITING to null, testing.test(cleanup))
        val tested = status(installed = bundle, voice = VoiceState(VoiceState.Phase.TESTED, cleanup = Working(cleanup, "gpu")))
        assertEquals(Tested.FAILED to null, tested.test(speech))
        assertEquals(Tested.WORKS to "gpu", tested.test(cleanup))
    }

    @Test
    fun setupKnowsWhetherVoiceIsItsTurnRunningOrImpossible() {
        fun voice(s: VoiceStatus) = dev.flowtype.settings.pages.SetupSteps.voice(s).name
        val works = VoiceState(VoiceState.Phase.TESTED, speech = Working(speech, "cpu"))
        assertEquals("OFFER", voice(status()))
        assertEquals("UNAVAILABLE", voice(status(supported = false, available = null)))
        assertEquals("RUNNING", voice(status(State.WAITING)))
        assertEquals("STUCK", voice(status(State.FAILED)))
        assertEquals("RUNNING", voice(status(available = null, installed = bundle, voice = VoiceState(VoiceState.Phase.TESTING))))
        assertEquals("speech is enough", "WORKS", voice(status(available = null, installed = bundle, voice = works)))
        assertEquals("BROKEN", voice(status(available = null, installed = bundle, voice = VoiceState(VoiceState.Phase.TESTED))))
    }

    @Test
    fun thePickCountsUnlessThePhoneLacksTheMemory() {
        val standard = VoiceChoice(VoiceSize.STANDARD, 3_100_000_000, 3_100_000_000, fitsMemory = true)
        val lite = VoiceChoice(VoiceSize.LITE, 600_000_000, 600_000_000, fitsMemory = true)
        val both = status().copy(choices = listOf(standard, lite))
        assertEquals(standard, both.chosen(null))
        assertEquals(lite, both.chosen(VoiceSize.LITE))
        assertEquals(2, both.pickable.size)
        val small = status().copy(choices = listOf(standard.copy(fitsMemory = false), lite))
        assertEquals(lite, small.chosen(null))
        assertEquals(lite, small.chosen(VoiceSize.STANDARD))
        assertEquals("one bundle is no choice", 0, status().copy(choices = listOf(standard)).pickable.size)
        val full = status(free = 2_000_000_000).copy(choices = listOf(standard, lite))
        assertEquals(lite, full.chosen(null))
        assertTrue(full.fits(lite))
        assertFalse(full.fits(standard))
    }

    @Test
    fun liteLacksNoCleanup() {
        assertTrue(status(installed = bundle).hasCleanup)
        assertFalse(status(installed = bundle.copy(bundle = "lite", models = listOf(speech))).hasCleanup)
    }

    @Test
    fun anAddedLanguageShowsHowItDid() {
        val chinese = InstalledModel("z", "Chinese", "speech:zh", "e", listOf("gpu", "cpu"), emptyMap(), 30)
        val with = bundle.copy(models = bundle.models + chinese)
        val tested = VoiceState(VoiceState.Phase.TESTED, Working(speech, "cpu"), Working(cleanup, "gpu"))
        assertEquals(Tested.FAILED to null, status(installed = with, voice = tested).test(chinese))
        val works = status(installed = with, voice = tested.copy(languages = listOf(Working(chinese, "gpu"))))
        assertEquals(Tested.WORKS to "gpu", works.test(chinese))
        assertEquals(Tested.WORKS to "cpu", works.test(speech))
        assertEquals(chinese, works.modelFor("zh"))
        assertNull(status(installed = bundle).modelFor("zh"))
    }

    @Test
    fun anotherModelIsOfferedOnlyWhenTheTestsAreDone() {
        val other = ModelDownloads.Replacement(700_000_000)
        val failed = VoiceState(VoiceState.Phase.TESTED)
        fun with(state: State = State.DONE, voice: VoiceState = failed, installed: InstalledBundle? = bundle) =
            status(state, available = null, installed = installed, voice = voice).copy(replacement = other)
        assertEquals(other, with().offered)
        assertNull("still testing", with(voice = VoiceState(VoiceState.Phase.TESTING)).offered)
        assertNull("a download is under way", with(State.DOWNLOADING).offered)
        assertNull("none to offer", status(State.DONE, available = null, installed = bundle, voice = failed).offered)
    }

    @Test
    fun noModelIsFetchedWithoutBeingAskedFor() {
        // Google Play: ask first, with the size. Only the page's button starts the second download.
        val models = "../models/src/main/kotlin/dev/flowtype/models"
        val callers = java.io.File(models).listFiles()!!.filter { it.name != "ModelDownloads.kt" } +
            java.io.File("src/main/kotlin/dev/flowtype/settings").walkTopDown().filter { it.isFile && it.name != "VoicePage.kt" }
        for (file in callers) assertFalse(file.name, file.readText().contains("startReplacement"))
        val page = java.io.File("src/main/kotlin/dev/flowtype/settings/pages/VoicePage.kt").readText()
        assertEquals("only from the button", 1, Regex("startReplacement").findAll(page).count())
        assertTrue(page.contains("fun replace()"))
    }
}
