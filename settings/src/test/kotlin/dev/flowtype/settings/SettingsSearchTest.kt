package dev.flowtype.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val strings: Map<String, String> = listOf("strings", "search").flatMap { file ->
        Regex("""<string name="(\w+)"[^>]*>(.*?)</string>""").findAll(File("src/main/res/values/$file.xml").readText())
            .map { it.groupValues[1] to it.groupValues[2].replace("&amp;", "&").replace("\\'", "'") }
    }.toMap()
    private val names: Map<Int, String> = R.string::class.java.fields.associate { it.getInt(null) to it.name }

    private fun text(id: Int) = strings.getValue(names.getValue(id))

    private fun find(query: String) = SettingsSearch.find(query) { text(it) }.map { text(it.title) }

    @Test
    fun everySettingOnAPageIsFound() {
        val title = Regex("""(?:SwitchRow|SwitchCard|NavCard|StepperSlider|SectionCard|CardTitle)\(\s*(?:label = )?stringResource\(R\.string\.(\w+)""")
        val shown = File("src/main/kotlin/dev/flowtype/settings/pages").listFiles()!!
            .flatMap { title.findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()
        assertTrue("found the pages' titles", shown.size > 40)
        val leftOut = mapOf(
            "advanced_debug" to "test builds only",
            "report_filled_title" to "under Report a Problem",
            "advanced_long_press_label" to "under Long-Press Delay",
            "advanced_vibration_length" to "under Fixed Vibration Length",
            "sound_click_strength" to "under Vibration",
            "sound_delete_ticks" to "under Vibration",
            "sound_system_volume" to "under Key Sounds",
            "sound_volume" to "under Key Sounds",
            "tune_done" to "the end of the tune-up",
            "typing_section_correction" to "a heading",
            "typing_section_suggestions" to "a heading",
            "typing_section_swiping" to "a heading",
            "voice_setup_title" to "a suggestion on Home",
        )
        val findable = SettingsSearch.all.map { names.getValue(it.title) }
        assertEquals("add these to SettingsSearch", emptySet<String>(), shown - findable.toSet() - leftOut.keys)
        assertEquals("once each", findable.size, findable.toSet().size)
    }

    @Test
    fun eachResultIsOnThePageItOpens() {
        val pages = mapOf(
            Page.APPEARANCE to listOf("AppearancePage"), Page.TYPING to listOf("TypingPages"), Page.TUNE to listOf("TunePage"),
            Page.SOUND to listOf("SoundPages"), Page.VOICE to listOf("VoicePage"), Page.VOCABULARY to listOf("VocabularyPage"),
            Page.PRIVACY to listOf("PrivacyPage", "LearnedWordsCard"), Page.LICENCES to listOf("LicencesPage"), Page.REPORT to listOf("ReportPage"),
        ).mapValues { (_, files) -> files.joinToString("") { File("src/main/kotlin/dev/flowtype/settings/pages/$it.kt").readText() } }
        for (entry in SettingsSearch.all) {
            val page = (entry.place as? Place.On)?.page ?: continue
            val name = names.getValue(entry.title)
            assertTrue("$name on $page", Regex("""R\.string\.$name\b""").containsMatchIn(pages.getValue(page)))
        }
    }

    @Test
    fun findsWhatPeopleCallIt() {
        for ((query, first) in listOf(
            "dark" to "Light or Dark",
            "haptic" to "Vibration",
            "backspace" to "Vibration",
            "copy" to "Clipboard History",
            "colour" to "Theme",
            "numbers" to "Number Row",
            "profanity" to "Block Offensive Words",
            "one handed" to "Keyboard Size & Position",
            "dyslexia" to "Key Font",
        )) assertTrue("$query finds ${find(query)}", first in find(query))
        assertEquals("the title's own word first", "Swipe Typing", find("swipe").first())
        assertEquals("Theme", find("theme").first())
    }

    @Test
    fun pointsToWhatIsDoneOnTheKeyboard() {
        for ((query, title) in listOf(
            "edit layout" to "Move or Resize the Keyboard",
            "resize" to "Move or Resize the Keyboard",
            "remove emoji key" to "Resize, Move or Remove Keys",
            "tilt" to "Tilt the Split Keyboard",
            "cursor" to "Move the Cursor",
            "skin tone" to "Emoji Skin Tones",
            "scratch that" to "Correct a Dictation by Voice",
            "read aloud" to "Hear a Translation",
        )) assertTrue("$query finds ${find(query)}", title in find(query))
        // The pointers name the button as it looks and is.
        assertTrue(File("../third_party/latinime/java/res/layout/suggestions_strip.xml").readText().contains("@drawable/flow_ic_keyboard_settings"))
        assertTrue(text(R.string.nudge_layout_how).startsWith("Tap the keyboard and cog button at the left end"))
    }

    @Test
    fun howItIsTypedDoesntMatter() {
        assertEquals(find("autocorrect"), find("Auto-Correct"))
        assertEquals(find("autocorrect"), find("  auto correct "))
        assertEquals(find("theme"), find("THÉME"))
        assertTrue("Data & Privacy" in find("data & privacy"))
        assertTrue("while typing", "Vibration" in find("vibr"))
        assertEquals(emptyList<String>(), find(" & "))
        assertEquals(emptyList<String>(), find("xylophone"))
        assertFalse("the middle of a word doesn't count", "Theme" in find("heme"))
    }

    @Test
    fun whatIsSearchedForIsNotKept() {
        for (file in listOf("SettingsSearch.kt", "ui/Search.kt")) {
            val source = File("src/main/kotlin/dev/flowtype/settings/$file").readText()
            for (bad in listOf("Log.", "println", "SharedPreferences", "Pref(", "File(")) assertFalse("$file has $bad", source.contains(bad))
        }
    }
}
