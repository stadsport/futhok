package dev.flowtype.settings

import androidx.annotation.StringRes
import java.text.Normalizer
import java.util.Locale

/** Where the search leads to. */
sealed interface Place {
    /** A setting on [page], or the page itself. */
    data class On(val page: Page) : Place

    /** Android's own list of languages. */
    data object Languages : Place

    /** Nothing to open: it is done on the keyboard, and the text says how. */
    data class Keyboard(@StringRes val how: Int) : Place
}

/** Something the search on the first page finds: its title as on its page, and other [words] for it. */
class Findable(@StringRes val title: Int, @StringRes val words: Int, val place: Place)

/**
 * Everything the search finds. `SettingsSearchTest` fails when a setting on a page is missing here.
 * Searching happens in memory only: what is searched for is not kept or logged.
 */
object SettingsSearch {
    private fun on(page: Page, vararg settings: Pair<Int, Int>) =
        settings.map { (title, words) -> Findable(title, words, Place.On(page)) }

    private fun keyboard(title: Int, words: Int, how: Int) = Findable(title, words, Place.Keyboard(how))

    val all: List<Findable> =
        on(
            Page.APPEARANCE,
            R.string.home_appearance to R.string.find_appearance,
            R.string.appearance_mode to R.string.find_mode,
            R.string.appearance_theme to R.string.find_theme,
            R.string.appearance_accent to R.string.find_accent,
            R.string.appearance_font to R.string.find_font,
            R.string.appearance_label_size to R.string.find_label_size,
            R.string.appearance_split to R.string.find_split,
            R.string.appearance_number_row to R.string.find_number_row,
            R.string.appearance_placement to R.string.find_placement,
            R.string.appearance_custom_styles to R.string.find_custom_styles,
        ) + on(
            Page.TYPING,
            R.string.home_typing to R.string.find_typing,
            R.string.typing_autocorrect to R.string.find_autocorrect,
            R.string.typing_auto_cap to R.string.find_auto_cap,
            R.string.typing_double_space to R.string.find_double_space,
            R.string.typing_adapt to R.string.find_adapt,
        ) + on(
            Page.TUNE,
            R.string.tune_title to R.string.find_tune,
        ) + on(
            Page.TYPING,
            R.string.swipe_enabled to R.string.find_swipe,
            R.string.swipe_floating_word to R.string.find_floating_word,
            R.string.swipe_trail to R.string.find_trail,
            R.string.typing_suggestions to R.string.find_suggestions,
            R.string.typing_next_word to R.string.find_next_word,
            R.string.typing_emoji to R.string.find_emoji,
            R.string.typing_learn to R.string.find_learn,
            R.string.typing_block_offensive to R.string.find_offensive,
            R.string.typing_clipboard to R.string.find_clipboard,
            R.string.typing_translator to R.string.find_translator,
            R.string.typing_personal_dictionary to R.string.find_dictionary,
        ) + on(
            Page.SOUND,
            R.string.home_sound to R.string.find_sound,
            R.string.sound_vibration to R.string.find_vibration,
            R.string.sound_sounds to R.string.find_sounds,
            R.string.advanced_long_press to R.string.find_long_press,
            R.string.sound_popups to R.string.find_popups,
            R.string.advanced_popup_linger to R.string.find_linger,
            R.string.advanced_fixed_vibration to R.string.find_fixed_vibration,
            R.string.advanced_emoji_key to R.string.find_emoji_key,
        ) + on(
            Page.VOICE,
            R.string.voice_title to R.string.find_voice,
            R.string.dictation_title to R.string.find_dictation,
            R.string.dictation_mic_title to R.string.find_push,
            R.string.cleanup_title to R.string.find_cleanup,
            R.string.voice_change_title to R.string.find_voice_change,
            R.string.voice_chinese_title to R.string.find_chinese,
            R.string.voice_installed_title to R.string.find_installed,
            R.string.voice_mobile_data to R.string.find_mobile_data,
            R.string.voice_about_title to R.string.find_files,
        ) + on(
            Page.VOCABULARY,
            R.string.vocabulary_title to R.string.find_vocabulary,
        ) + Findable(R.string.home_languages, R.string.find_languages, Place.Languages) + on(
            Page.PRIVACY,
            R.string.home_privacy to R.string.find_privacy,
            R.string.learned_title to R.string.find_learned,
            R.string.privacy_offline_title to R.string.find_offline,
            R.string.privacy_backup_title to R.string.find_backup,
            R.string.privacy_policy_title to R.string.find_policy,
        ) + on(
            Page.LICENCES,
            R.string.home_licences to R.string.find_licences,
        ) + on(
            Page.REPORT,
            R.string.home_report to R.string.find_report,
        ) + listOf(
            keyboard(R.string.nudge_layout, R.string.find_nudge_layout, R.string.nudge_layout_how),
            keyboard(R.string.nudge_keys, R.string.find_nudge_keys, R.string.nudge_keys_how),
            keyboard(R.string.nudge_tilt, R.string.find_nudge_tilt, R.string.nudge_tilt_how),
            keyboard(R.string.nudge_number_pad, R.string.find_nudge_number_pad, R.string.nudge_number_pad_how),
            keyboard(R.string.nudge_cursor, R.string.find_nudge_cursor, R.string.nudge_cursor_how),
            keyboard(R.string.nudge_accents, R.string.find_nudge_accents, R.string.nudge_accents_how),
            keyboard(R.string.nudge_skin, R.string.find_nudge_skin, R.string.nudge_skin_how),
            keyboard(R.string.nudge_spoken_edit, R.string.find_nudge_spoken_edit, R.string.nudge_spoken_edit_how),
            keyboard(R.string.nudge_speaker, R.string.find_nudge_speaker, R.string.nudge_speaker_how),
        )

    /**
     * What matches [query], best first. Every word of it has to begin a word of the title or of the
     * other words; matches in the title come first. [text] looks up a string.
     */
    fun find(query: String, entries: List<Findable> = all, text: (Int) -> String): List<Findable> {
        val wanted = words(query)
        if (wanted.isEmpty()) return emptyList()
        return entries.mapNotNull { entry ->
            val title = words(text(entry.title))
            val other = words(text(entry.words))
            // "auto correct" and "Auto-Capitalization" are written apart or together.
            val together = wanted.joinToString("")
            val score = when {
                title.joinToString("").startsWith(together) -> 0
                wanted.all { w -> title.any { it.startsWith(w) } } -> 1
                wanted.all { w -> (title + other).any { it.startsWith(w) } } -> 2
                (title + other).any { together.length > 3 && it.startsWith(together) } -> 2
                else -> return@mapNotNull null
            }
            entry to score
        }.sortedBy { it.second }.map { it.first }
    }

    /** Lower case, without accents and punctuation. */
    private fun words(text: String): List<String> =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("[\\p{M}'’]"), "")
            .lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
}
