package dev.flowtype.ime;

import android.content.SharedPreferences;

import com.android.inputmethod.latin.settings.Settings;
import com.android.inputmethod.latin.utils.JsonUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the user chose before: the emoji used last and most often, and a skin tone for each emoji that has them.
 * On the phone only, in the keyboard's settings.
 */
public final class EmojiChoices {
    static final int MAX_RECENT = 48;
    /** Emoji in the skin tone chosen for them, one after the other. */
    static final String PREF_TONES = "flow_emoji_tones";
    /** How often each emoji was used: "emoji count emoji count", the one used last first. */
    static final String PREF_COUNTS = "flow_emoji_counts";
    /** At this many uses all counts are halved, so that new habits overtake old ones. */
    static final int MAX_USES = 300;

    private final SharedPreferences mPrefs;

    public EmojiChoices(final SharedPreferences prefs) {
        mPrefs = prefs;
    }

    /** The emoji used last, newest first. LatinIME's setting: single characters are numbers. */
    public List<String> recent() {
        final List<String> out = new ArrayList<>();
        for (final Object o : JsonUtils.jsonStrToList(Settings.readEmojiRecentKeys(mPrefs))) {
            out.add(o instanceof Integer ? new String(Character.toChars((Integer) o)) : o.toString());
        }
        return out;
    }

    public void used(final String emoji) {
        Settings.writeEmojiRecentKeys(mPrefs,
                JsonUtils.listToJsonStr(new ArrayList<>(withFirst(recent(), emoji))));
        mPrefs.edit().putString(PREF_COUNTS,
                counted(mPrefs.getString(PREF_COUNTS, ""), emoji)).apply();
    }

    /** Up to [limit] emoji: the ones used most, then the ones used last, then [popular] ones. */
    public List<String> frequent(final int limit, final List<EmojiSet.Emoji> popular) {
        final List<String> more = recent();
        for (final EmojiSet.Emoji emoji : popular) more.add(inChosenTone(emoji));
        return frequent(mPrefs.getString(PREF_COUNTS, ""), more, limit);
    }

    static List<String> frequent(final String counts, final List<String> more, final int limit) {
        final Map<String, Integer> uses = parse(counts);
        final List<String> all = new ArrayList<>(uses.keySet());
        all.sort((a, b) -> uses.get(b) - uses.get(a)); // stable: the newer first
        all.addAll(more);
        final List<String> out = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        for (final String emoji : all) {
            if (out.size() < limit && seen.add(EmojiSet.plain(emoji))) out.add(emoji);
        }
        return out;
    }

    static String counted(final String counts, final String emoji) {
        final Map<String, Integer> old = parse(counts);
        final Map<String, Integer> now = new LinkedHashMap<>();
        now.put(emoji, 1);
        int total = 1;
        for (final Map.Entry<String, Integer> e : old.entrySet()) {
            if (EmojiSet.plain(e.getKey()).equals(EmojiSet.plain(emoji))) {
                now.merge(emoji, e.getValue(), Integer::sum);
            } else {
                now.put(e.getKey(), e.getValue());
            }
            total += e.getValue();
        }
        final List<String> out = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : now.entrySet()) {
            final int uses = total < MAX_USES ? e.getValue() : e.getValue() / 2;
            // Text smileys have no spaces inside; one that did could not be read back.
            if (uses > 0 && e.getKey().indexOf(' ') < 0) out.add(e.getKey() + " " + uses);
        }
        return String.join(" ", out);
    }

    private static Map<String, Integer> parse(final String counts) {
        final Map<String, Integer> out = new LinkedHashMap<>();
        final String[] part = split(counts);
        for (int i = 0; i + 1 < part.length; i += 2) {
            try {
                out.put(part[i], Integer.parseInt(part[i + 1]));
            } catch (NumberFormatException e) {
                return out;
            }
        }
        return out;
    }

    static List<String> withFirst(final List<String> recent, final String emoji) {
        final List<String> out = new ArrayList<>();
        out.add(emoji);
        for (final String old : recent) {
            if (out.size() < MAX_RECENT && !EmojiSet.plain(old).equals(EmojiSet.plain(emoji))) out.add(old);
        }
        return out;
    }

    /** [emoji] in the skin tone chosen for it before, or as it is. */
    public String inChosenTone(final EmojiSet.Emoji emoji) {
        if (emoji.tones.isEmpty()) return emoji.text;
        final String chosen = mPrefs.getString(PREF_TONES, "");
        for (final String tone : split(chosen)) if (emoji.tones.contains(tone)) return tone;
        return emoji.text;
    }

    /** Remembers [text], one of [emoji]'s skin tones or the one without. */
    public void chooseTone(final EmojiSet.Emoji emoji, final String text) {
        mPrefs.edit().putString(PREF_TONES,
                withTone(mPrefs.getString(PREF_TONES, ""), emoji, text)).apply();
    }

    static String withTone(final String chosen, final EmojiSet.Emoji emoji, final String text) {
        final List<String> out = new ArrayList<>();
        for (final String tone : split(chosen)) if (!emoji.tones.contains(tone)) out.add(tone);
        if (emoji.tones.contains(text)) out.add(text);
        return String.join(" ", out);
    }

    private static String[] split(final String chosen) {
        return chosen.isEmpty() ? new String[0] : chosen.split(" ");
    }
}
