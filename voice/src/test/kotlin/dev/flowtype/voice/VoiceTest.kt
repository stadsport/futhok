package dev.flowtype.voice

import dev.flowtype.models.SelfTest
import dev.flowtype.voice.client.VoiceProtocol
import dev.flowtype.models.VoiceModels
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun theAppShipsThePromptThatWasScored() {
        assertEquals(File("../eval/cleanup/system_prompt_v4.txt").readText(), File("src/main/assets/voice/cleanup_prompt.txt").readText())
        assertEquals("<dictation>um hi</dictation>", LiteRtLm.wrap("um hi"))
    }

    @Test
    fun modelsLoadOnlyInTheVoiceProcess() {
        VoiceProcess.require("dev.flowtype.app:voice")
        for (other in listOf("dev.flowtype.app", "dev.flowtype.app:models")) {
            assertFalse(VoiceProcess.isVoice(other))
            assertThrows(IllegalStateException::class.java) { VoiceProcess.require(other) }
        }
        val app = File("../app/src/main/AndroidManifest.xml").readText()
        assertTrue("listed without a permission of its own", app.contains("<process android:process=\":voice\" />"))
    }

    @Test
    fun findsFilesByTheirNameInTheList() {
        val files = mapOf("model_i8_stateful.tflite" to File("/f/3347"), "tokenizer.json" to File("/f/bd32"))
        assertEquals(File("/f/3347"), files.only("_i8_stateful.tflite"))
        assertThrows(IllegalStateException::class.java) { files.only(".litertlm") }
        assertThrows(IllegalStateException::class.java) { (files + ("b_i8_stateful.tflite" to File("/f/1"))).only("_i8_stateful.tflite") }
    }

    @Test
    fun givesInstalledFilesTheEndingLiteRtLmWants() {
        val installed = temporary.newFile("3bbd6af6").apply { writeText("model") }
        val folder = temporary.newFolder()
        repeat(2) {
            val link = LiteRtLm.withEnding(installed, ".litertlm", folder)
            assertEquals("3bbd6af6.litertlm", link.name)
            assertEquals("model", link.readText())
        }
        // The same name from an app folder that has moved: the link follows.
        val moved = File(temporary.newFolder(), "3bbd6af6").apply { writeText("moved") }
        assertEquals("moved", LiteRtLm.withEnding(moved, ".litertlm", folder).readText())
        val named = File("/f/gemma.litertlm")
        assertEquals(named, LiteRtLm.withEnding(named, ".litertlm", folder))
    }

    @Test
    fun phononUsesTheWindowLengthsItHas() {
        assertEquals(listOf("5", "7.5", "15"), Phonon.windowLengths(listOf("p_mel_15s.tflite", "p_mel_5s.tflite", "p_mel_7.5s.tflite", "p_decoder_i8.tflite")))
        assertThrows(IllegalStateException::class.java) { Phonon.windowLengths(listOf("p_decoder_i8.tflite")) }
    }

    @Test
    fun theSelfTestAcceptsSmallDifferencesOnly() {
        for (good in listOf(SelfTestCases.CLEANED, "Let’s meet on Wednesday at 3pm", "Let's meet Wednesday at 3 PM.", "Let's meet on Wednesday at 3:00 PM.")) {
            assertTrue(good, SelfTestCases.close(good, SelfTestCases.CLEANED))
        }
        for (bad in listOf("", "<pad><pad><pad>", SelfTestCases.SAID, "Let's meet. Let's meet. Let's meet. Let's meet.", "Sure! Here is the text: Let's meet on Wednesday at 3 PM.")) {
            assertFalse(bad, SelfTestCases.close(bad, SelfTestCases.CLEANED))
        }
        assertTrue(SelfTestCases.close("It was the Scarlet Letter in another form, the Scarlet Letter endowed with life", SelfTestCases.HEARD))
        assertFalse("half of it", SelfTestCases.close("It was the scarlet letter in another", SelfTestCases.HEARD))
    }

    @Test
    fun readsTheClip() {
        assertArrayEquals(floatArrayOf(0f, 1 / 32768f, -1f, -1 / 32768f, 255 / 32768f),
            SelfTestCases.pcm(byteArrayOf(0, 0, 1, 0, 0, -128, -1, -1, -1, 0)), 0f)
        val clip = SelfTestCases.pcm(File("src/main/assets/voice/self_test.pcm").readBytes())
        assertEquals(5.9, clip.size / 16_000.0, 0.1)
        assertTrue(clip.maxOf { abs(it) } in 0.05f..1f)
    }

    /** :models starts the service by name, because it cannot see this module. */
    @Test
    fun theServiceIsWhereModelsLooksForItAndInTheVoiceProcess() {
        assertEquals(VoiceModels.CACHE_FOLDER, VoiceEngines.CACHE_FOLDER)
        assertEquals(VoiceProtocol.SERVICE_CLASS, VoiceSessionService::class.java.name)
        assertEquals(SelfTest.SERVICE_CLASS, SelfTestService::class.java.name)
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:name=\".SelfTestService\""))
        assertEquals(Regex("<(service|receiver|activity|provider)\\b").findAll(manifest).count(),
            Regex("android:process=\":voice\"").findAll(manifest).count())
    }

    @Test
    fun argmaxLooksOnlyInsideItsRange() {
        val values = floatArrayOf(9f, 1f, 3f, 2f, 8f)
        assertEquals(2, argmax(values, 1, 4))
        assertEquals(1, argmax(values, 1, 2))
    }
}
