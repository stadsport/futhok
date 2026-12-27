package dev.flowtype.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every setting on upstream's Preferences, Text correction, Gesture typing and Advanced screens
 * is on one of FlowType's pages, or dropped on purpose; and the pages read the same defaults as
 * the keyboard.
 */
class SettingsCoverageTest {
    private val pages = File("src/main/kotlin/dev/flowtype/settings/pages")
        .listFiles()!!.filter { it.name.endsWith(".kt") }.joinToString("\n") { it.readText() }

    /** `Settings.PREF_*` constants and their values, read from the source (the class needs Android). */
    private val constants: Map<String, String> =
        Regex("""public static final String (PREF_[A-Z_]+)\s*=\s*"([^"]+)"""")
            .findAll(File("../third_party/latinime/java/src/com/android/inputmethod/latin/settings/Settings.java").readText())
            .associate { it.groupValues[1] to it.groupValues[2] }

    /** The values of the `Settings.PREF_*` constants the pages use. */
    private fun keysOnPages(): Set<String> =
        Regex("""Settings\.(PREF_[A-Z_]+)""").findAll(pages).map { m ->
            constants[m.groupValues[1]] ?: error("no constant ${m.groupValues[1]}")
        }.toSet()

    private fun upstreamKeys(screen: String): Set<String> =
        Regex("""android:key="([^"]+)"""")
            .findAll(File("../third_party/latinime/java/res/xml/$screen").readText())
            .map { it.groupValues[1] }.toSet()

    /** Upstream settings FlowType leaves out, and why. */
    private val dropped = mapOf(
        "screen_correction" to "the screen itself",
        "pref_key_use_contacts_dict" to "Google Play allows contacts access only for core functionality (docs/PLAY.md)",
        "screen_gesture" to "the screen itself",
        "screen_advanced" to "the screen itself",
        "pref_voice_input_key" to "upstream's voice key; the mic key has its own settings on the Voice Dictation page",
        "configure_dictionaries_key" to "add-on dictionaries are downloads; FlowType ships its own",
        "pref_show_setup_wizard_icon" to "the app icon opens the settings",
        "edit_personal_dictionary" to "a page link on Typing & Swiping",
        "screen_debug" to "a page link on Home, in test builds",
    )

    @Test
    fun everyUpstreamSettingIsOnAPageOrDroppedOnPurpose() {
        val upstream = listOf(
            "prefs_screen_preferences.xml",
            "prefs_screen_correction.xml",
            "prefs_screen_gesture.xml",
            "prefs_screen_advanced.xml",
        ).flatMap { upstreamKeys(it) }.toSet()
        val missing = upstream - keysOnPages() - dropped.keys
        assertEquals("settings no page shows", emptySet<String>(), missing)
    }

    @Test
    fun fixedDefaultsMatchTheKeyboard() {
        // Where a page passes a literal default, the keyboard must read the same one.
        val keyboard = File("../third_party/latinime/java/src/com/android/inputmethod/latin/settings")
            .listFiles()!!.joinToString("\n") { it.readText() }
        val literal = Regex("""rememberBooleanPref\(Settings\.(PREF_[A-Z_]+), (true|false)\)""").findAll(pages).toList()
        assertTrue("found the pages' literal defaults", literal.size >= 7)
        for (m in literal) {
            val (name, default) = m.destructured
            val read = Regex("""getBoolean\(\s*(?:Settings\.)?$name,\s*(true|false)\)""").find(keyboard)
            assertEquals("the keyboard's default for $name", default, read?.groupValues?.get(1))
        }
    }

    @Test
    fun theMicKeyIsHeldWhileTalkingUnlessChosenOtherwiseForThePageAndTheKeyboard() {
        // Both ask Dictation.micKey, which falls back on the Push to Talk switch of before.
        assertTrue(dev.flowtype.ime.Dictation.PUSH_TO_TALK_DEFAULT)
        assertTrue("PREF_PUSH_TO_TALK, Dictation.PUSH_TO_TALK_DEFAULT)" in pages)
        assertTrue("Dictation.micKey(chosen, pushToTalk)" in pages)
        val keyboard = File("../third_party/latinime/java/src/com/android/inputmethod/latin/settings/SettingsValues.java").readText()
        assertTrue("mMicKey = dev.flowtype.ime.Dictation.micKey(prefs);" in keyboard)
    }

    @Test
    fun resourceDefaultsAreTheKeyboards() {
        // Defaults that differ by device come from the keyboard's own resources, never literals.
        for (name in listOf("PREF_VIBRATE_ON", "PREF_SOUND_ON", "PREF_POPUP_ON",
                "PREF_BIGRAM_PREDICTIONS", "PREF_BLOCK_POTENTIALLY_OFFENSIVE")) {
            assertTrue(name, Regex("""rememberBooleanPref\(\s*Settings\.$name,\s*booleanResource\(""").containsMatchIn(pages))
        }
    }
}
