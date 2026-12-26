package dev.flowtype.settings

import dev.flowtype.ime.Dictation
import dev.flowtype.settings.pages.SetupArt
import dev.flowtype.settings.pages.SetupState
import dev.flowtype.settings.pages.SetupStep
import dev.flowtype.settings.pages.SetupSteps
import dev.flowtype.settings.pages.SetupSteps.State
import dev.flowtype.settings.pages.SetupSteps.Tune
import dev.flowtype.settings.pages.SetupSteps.Voice
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupStepsTest {
    private fun states(
        keyboard: SetupState = SetupState.READY, voice: Voice? = Voice.OFFER, voiceSkipped: Boolean = false,
        microphone: Boolean = false, microphoneSkipped: Boolean = false, tune: Tune = Tune.OFFER,
    ) = SetupSteps.states(keyboard, voice, voiceSkipped, microphone, microphoneSkipped, tune)

    /** The states without the last page's. */
    private fun steps(
        keyboard: SetupState = SetupState.READY, voice: Voice? = Voice.OFFER, voiceSkipped: Boolean = false,
        microphone: Boolean = false, microphoneSkipped: Boolean = false,
    ) = states(keyboard, voice, voiceSkipped, microphone, microphoneSkipped).values.toList().dropLast(1)

    @Test
    fun eachStepsStateComesFromThePhone() {
        val (later, now, done) = listOf(State.LATER, State.NOW, State.DONE)
        assertEquals(listOf(now, later, later, later, later), steps(SetupState.NOT_ENABLED))
        assertEquals(listOf(done, now, later, later, later), steps(SetupState.NOT_CURRENT))
        assertEquals(listOf(done, done, now, later, now), steps())
        assertEquals("not read yet", listOf(done, done, later, later, now), steps(voice = null))
        assertEquals("the rest doesn't wait for the download", listOf(done, done, State.RUNNING, now, now), steps(voice = Voice.RUNNING))
        assertEquals(listOf(done, done, done, done, now), steps(voice = Voice.WORKS, microphone = true))
    }

    @Test
    fun voiceCanBePutOff() {
        assertEquals("no microphone without models", listOf(State.DONE, State.DONE, State.SKIPPED, State.NOW), steps(voiceSkipped = true))
        assertEquals("a paused or failed download too", State.SKIPPED, steps(voice = Voice.STUCK, voiceSkipped = true)[2])
        assertEquals("downloading after all", State.RUNNING, steps(voice = Voice.RUNNING, voiceSkipped = true)[2])
        assertEquals(listOf(State.DONE, State.DONE, State.DONE, State.SKIPPED, State.NOW), steps(voice = Voice.WORKS, microphoneSkipped = true))
        assertEquals("a download that stopped is the user's turn", State.NOW, steps(voice = Voice.STUCK, microphone = true)[2])
    }

    @Test
    fun aPhoneWithoutVoiceStillGetsToTyping() {
        for (voice in listOf(Voice.UNAVAILABLE, Voice.BROKEN)) {
            val states = states(voice = voice)
            assertEquals(State.UNAVAILABLE, states[SetupStep.VOICE])
            assertFalse(SetupStep.MICROPHONE in states)
            assertEquals(State.NOW, states[SetupStep.TUNE])
            assertTrue("it says why, and there is a way on", SetupSteps.hasNext(SetupStep.VOICE, State.UNAVAILABLE))
        }
    }

    @Test
    fun onePageFollowsTheOther() {
        var page: SetupStep? = null
        var before: State? = null
        fun go(states: Map<SetupStep, State>): SetupStep = SetupSteps.page(page, before, states).also { page = it; before = states[it] }

        assertEquals(SetupStep.ENABLE, go(states(SetupState.NOT_ENABLED, voice = null)))
        assertEquals(SetupStep.SWITCH, go(states(SetupState.NOT_CURRENT)))
        assertEquals(SetupStep.VOICE, go(states()))
        assertEquals("the progress stays in sight, with a Next button", SetupStep.VOICE, go(states(voice = Voice.RUNNING)))
        assertTrue(SetupSteps.hasNext(SetupStep.VOICE, State.RUNNING))
        page = SetupStep.MICROPHONE
        before = State.NOW
        assertEquals(SetupStep.MICROPHONE, go(states(voice = Voice.RUNNING)))
        assertEquals(SetupStep.TUNE, go(states(voice = Voice.RUNNING, microphone = true)))
        assertEquals("a failed download doesn't interrupt the tuning", SetupStep.TUNE, go(states(voice = Voice.STUCK, microphone = true)))
        assertEquals(SetupStep.FINISH, go(states(voice = Voice.WORKS, microphone = true, tune = Tune.DONE)))
        assertEquals("unfolded: this screen isn't tuned", SetupStep.FINISH, go(states(voice = Voice.WORKS, microphone = true)))
        assertFalse(SetupSteps.hasNext(SetupStep.FINISH, State.NOW))
    }

    @Test
    fun puttingOffGoesOnToo() {
        assertEquals("voice, and with it the microphone", SetupStep.TUNE, SetupSteps.page(SetupStep.VOICE, State.NOW, states(voiceSkipped = true)))
        assertEquals(SetupStep.TUNE, SetupSteps.page(SetupStep.MICROPHONE, State.NOW, states(voice = Voice.WORKS, microphoneSkipped = true)))
        assertEquals(SetupStep.FINISH, SetupSteps.page(SetupStep.TUNE, State.NOW, states(voiceSkipped = true, tune = Tune.SKIPPED)))
    }

    @Test
    fun goingBackStays() {
        val states = states(voiceSkipped = true)
        assertEquals(SetupStep.SWITCH, SetupSteps.page(SetupStep.SWITCH, State.DONE, states))
        assertEquals(SetupStep.VOICE, SetupSteps.page(SetupStep.VOICE, State.SKIPPED, states))
    }

    @Test
    fun startsWhereItWasLeft() {
        assertEquals("read in a moment", SetupStep.VOICE, SetupSteps.page(null, null, states(voice = null)))
        assertEquals("already there", SetupStep.MICROPHONE, SetupSteps.page(SetupStep.VOICE, State.LATER, states(voice = Voice.WORKS)))
        assertEquals(SetupStep.TUNE, SetupSteps.page(null, null, states(voice = Voice.WORKS, microphone = true)))
        assertEquals("another keyboard was chosen", SetupStep.SWITCH, SetupSteps.page(SetupStep.TUNE, State.NOW, states(SetupState.NOT_CURRENT)))
    }

    @Test
    fun aScreenReaderHasNothingToTune() {
        val states = states(voice = Voice.WORKS, microphone = true, tune = Tune.NONE)
        assertFalse(SetupStep.TUNE in states)
        assertEquals(SetupStep.FINISH, SetupSteps.page(null, null, states))
    }

    private fun extras(theme: Boolean? = false, micKey: Boolean? = false, toured: Int? = 0, voice: Voice? = Voice.WORKS, microphone: Boolean = true, microphoneSkipped: Boolean = false, voiceSkipped: Boolean = false) =
        SetupSteps.states(SetupState.READY, voice, voiceSkipped, microphone, microphoneSkipped, Tune.DONE, SetupSteps.Extras(theme, micKey, toured))

    @Test
    fun theColoursComeFirstAndTheTourLast() {
        assertEquals(
            listOf(
                SetupStep.THEME, SetupStep.ENABLE, SetupStep.SWITCH, SetupStep.VOICE, SetupStep.MICROPHONE, SetupStep.MIC_KEY,
                SetupStep.TUNE, SetupStep.TOUR_LAYOUT, SetupStep.TOUR_CURSOR, SetupStep.TOUR_PRIVATE, SetupStep.FINISH,
            ),
            extras().keys.toList(),
        )
        assertEquals("before Futhok is even turned on", SetupStep.THEME, SetupSteps.page(null, null,
            SetupSteps.states(SetupState.NOT_ENABLED, null, false, false, false, Tune.OFFER, SetupSteps.Extras(false, false, 0))))
        assertFalse("the tour waits for a keyboard to show it on", SetupSteps.states(SetupState.NOT_CURRENT, null, false, false, false, Tune.OFFER, SetupSteps.Extras(true, false, 0))
            .getValue(SetupStep.TOUR_LAYOUT) == State.NOW)
    }

    @Test
    fun aPageThatAsksOrShowsIsLeftWithNext() {
        var states = extras()
        assertEquals(SetupStep.THEME, SetupSteps.page(null, null, states))
        assertTrue(SetupSteps.nextConfirms(SetupStep.THEME, states[SetupStep.THEME]))
        states = extras(theme = true)
        assertEquals(SetupStep.MIC_KEY, SetupSteps.page(SetupStep.THEME, State.NOW, states))
        states = extras(theme = true, micKey = true)
        assertEquals(SetupStep.TOUR_LAYOUT, SetupSteps.page(SetupStep.MIC_KEY, State.NOW, states))
        states = extras(theme = true, micKey = true, toured = 1)
        assertEquals(SetupStep.TOUR_CURSOR, SetupSteps.page(SetupStep.TOUR_LAYOUT, State.NOW, states))
        states = extras(theme = true, micKey = true, toured = 3)
        assertEquals(SetupStep.FINISH, SetupSteps.page(SetupStep.TOUR_PRIVATE, State.NOW, states))
        assertFalse("seen again with Back: an ordinary Next", SetupSteps.nextConfirms(SetupStep.THEME, states[SetupStep.THEME]))
        assertTrue(SetupSteps.hasNext(SetupStep.THEME, states[SetupStep.THEME]))
        assertFalse("nothing to confirm on the others", SetupSteps.nextConfirms(SetupStep.VOICE, State.NOW))
    }

    @Test
    fun theRestCanBeSkippedOnceFuthokIsTheKeyboard() {
        for (step in SetupStep.values()) {
            assertFalse("nothing to type with yet", SetupSteps.canSkip(SetupState.NOT_ENABLED, step))
            assertFalse(SetupSteps.canSkip(SetupState.NOT_CURRENT, step))
            assertEquals("the closing page has Finish", step != SetupStep.FINISH, SetupSteps.canSkip(SetupState.READY, step))
        }
    }

    @Test
    fun theMicKeyIsAskedOnlyOfWhoeverWillUseIt() {
        assertEquals("the microphone comes first", State.LATER, extras(microphone = false).getValue(SetupStep.MIC_KEY))
        assertEquals("still downloading: the choice doesn't wait", State.NOW, extras(voice = Voice.RUNNING).getValue(SetupStep.MIC_KEY))
        assertFalse("not now", SetupStep.MIC_KEY in extras(microphone = false, microphoneSkipped = true))
        assertFalse("no voice", SetupStep.MIC_KEY in extras(voiceSkipped = true, voice = Voice.OFFER))
        assertFalse("can't work here", SetupStep.MIC_KEY in extras(voice = Voice.UNAVAILABLE))
        assertFalse("a screen reader: nothing to choose", SetupStep.MIC_KEY in extras(micKey = null))
    }

    @Test
    fun everyPageHasAPictureThatLoopsAndCanStandStill() {
        for (step in SetupStep.values()) {
            assertTrue(step.name, SetupArt.periodMs(step) in 2500..6500)
            assertTrue("not while it fades in or out", SetupArt.rest(step) > 0.05f && SetupArt.rest(step) < 0.95f)
            assertEquals("only the closing page plays once", step != SetupStep.FINISH, SetupArt.loops(step))
        }
        assertEquals(0f, SetupArt.seg(0.1f, 0.2f, 0.4f), 0f)
        assertEquals(0.5f, SetupArt.seg(0.3f, 0.2f, 0.4f), 1e-5f)
        assertEquals(1f, SetupArt.seg(0.9f, 0.2f, 0.4f), 0f)
        assertEquals(1f, SetupArt.bump(0.3f, 0.2f, 0.4f), 1e-5f)
    }

    @Test
    fun theMicPictureTellsEachWayAsTheKeyboardDoesIt() {
        val tap = SetupArt.micStory(Dictation.MIC_TAP)
        val hold = SetupArt.micStory(Dictation.MIC_HOLD)
        val talk = SetupArt.micStory(Dictation.MIC_TALK)
        assertTrue("a tap is short, a hold is not", tap.downs[0].let { it.second - it.first } < 0.08f && hold.downs[0].let { it.second - it.first } > 0.12f)
        assertTrue("a tap opens it on the way up", tap.opens.first >= tap.downs[0].second)
        assertTrue("a hold fills the bar under the finger", hold.opens.first > hold.downs[0].first && hold.opens.second <= hold.downs[0].second)
        assertEquals("both stop with a second tap and stay open", 2, tap.downs.size + hold.downs.size - 2)
        assertTrue(tap.closes == null && hold.closes == null)
        assertEquals("held all the while", 1, talk.downs.size)
        assertEquals("it listens until the finger lifts", talk.downs[0].second, talk.listens.second, 0f)
        assertTrue("and then the bar goes", talk.closes!!.first >= talk.downs[0].second)
        for (story in listOf(tap, hold, talk)) {
            assertTrue(story.listens.first >= story.opens.second)
            assertTrue("the words come after the talking", story.writes.first >= story.listens.second)
        }
    }

    @Test
    fun theNewPagesNameWhatIsThere() {
        val strings = File("src/main/res/values/strings.xml").readText()
        val keyboard = File("../ime/src/main/res/values/flowtype_strings.xml").readText()
        fun text(name: String, from: String = strings) = from.substringAfter("name=\"$name\">").substringBefore("<")
        assertTrue(text("setup_theme_note").contains(text("home_appearance")))
        assertTrue(text("setup_mic_key_note").contains(text("voice_title")))
        assertTrue(text("setup_tour_layout").contains("Tap ${text("flow_placement_keys", keyboard)} "))
        for (name in listOf("setup_mic_key_tap", "setup_mic_key_hold", "setup_mic_key_talk", "setup_tour_cursor", "setup_tour_private"))
            assertTrue("$name stays short", text(name).length <= 170)
    }

    @Test
    fun theTipNamesWhatIsInTheSettings() {
        val strings = File("src/main/res/values/strings.xml").readText()
        fun text(name: String) = strings.substringAfter("name=\"$name\">").substringBefore("<")
        for (name in listOf("home_typing", "typing_adapt_tune")) assertTrue(name, text("setup_tune_tip").contains(text(name)))
    }

    @Test
    fun setupOpensOnlyForSomeoneNew() {
        assertTrue(SetupSteps.opensFirst(begun = false, finished = false, SetupState.NOT_ENABLED))
        assertTrue(SetupSteps.opensFirst(begun = false, finished = false, SetupState.NOT_CURRENT))
        assertFalse("already in use, as before there was a setup", SetupSteps.opensFirst(begun = false, finished = false, SetupState.READY))
        assertTrue("restarted halfway", SetupSteps.opensFirst(begun = true, finished = false, SetupState.READY))
        assertFalse("just using another keyboard", SetupSteps.opensFirst(begun = true, finished = true, SetupState.NOT_CURRENT))
    }

    @Test
    fun nothingSaysDictationIsStillToCome() {
        val strings = File("src/main/res/values/strings.xml").readText()
        assertFalse(strings.contains("isn\\'t in Futhok yet") || strings.contains("comes to Futhok") || strings.contains("When it arrives"))
    }
}
