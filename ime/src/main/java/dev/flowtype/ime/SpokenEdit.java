package dev.flowtype.ime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A dictation that changes the one before it (docs/phases/phase-4.md, "Spoken edits"). The rule is
 * the owner's: only clear evidence makes it an edit, anything else is text. Clear means it names
 * words of the last dictation ("change Tuesday to Wednesday") or starts with "scratch that". What
 * only may be one ("actually, make it four") is written as text, with a button to apply it
 * ({@link #mayCorrect}). Fixed rules, no model.
 */
final class SpokenEdit {
    /** The last dictation after the edit, for one that is done; null for a take-back. */
    final String result;
    /** For a take-back: what is left of the last dictation, and what was said instead. */
    final String kept;
    final String rest;

    private SpokenEdit(final String result, final String kept, final String rest) {
        this.result = result;
        this.kept = kept;
        this.rest = rest;
    }

    private static final int I = Pattern.CASE_INSENSITIVE;
    private static final String POLITE = "(?:(?:please|now|actually|ok|okay|no|and|can you|could you)[, ]+)*";
    private static final String END = "[.!?]*\\s*$";
    private static final Pattern SWAP = Pattern.compile("^\\s*" + POLITE
            + "(?:change|switch|replace|swap)\\s+(?:the (?:word|name)\\s+)?(.+)" + END, I);
    private static final Pattern BETWEEN = Pattern.compile("\\s+(?:to|with|for|into)\\s+(?:the (?:word|name)\\s+)?", I);
    private static final Pattern REMOVE = Pattern.compile("^\\s*" + POLITE
            + "(?:remove|delete|take out|take away)\\s+(?:the (?:word|name)s?\\s+)?(.+?)" + END, I);
    private static final Pattern LAST_PART = Pattern.compile("the last (word|sentence)", I);
    private static final Pattern TAKE_BACK = Pattern.compile("^\\s*(?:(?:no|wait|actually|oh)[, ]+)*scratch that[\\s.,!?:;-]*", I);

    /** The edit [said] makes to [last], or null if it is not clearly one. */
    static SpokenEdit of(final String said, final String last) {
        final Matcher back = TAKE_BACK.matcher(said);
        if (back.find()) {
            final String rest = said.substring(back.end()).trim();
            return rest.isEmpty() ? null : new SpokenEdit(null, withoutLastSentence(last), rest);
        }
        // Two sentences are more than an edit.
        if (said.trim().replaceAll("[.!?]+$", "").matches("(?s).*[.!?]\\s.*")) return null;
        final Matcher swap = SWAP.matcher(said);
        if (swap.find()) {
            final String both = swap.group(1).replaceAll("[.!?]+$", "");
            final Matcher between = BETWEEN.matcher(both);
            // "Change from two to four to five": the first cut whose words are there.
            for (int from = 0; between.find(from); from = between.start() + 1) {
                final String result = swap(last, both.substring(0, between.start()).replaceFirst("(?i)^from\\s+", ""),
                        both.substring(between.end()));
                if (result != null) return new SpokenEdit(result, null, null);
            }
            return null;
        }
        final Matcher remove = REMOVE.matcher(said);
        if (!remove.find()) return null;
        final Matcher part = LAST_PART.matcher(remove.group(1));
        final String result = part.matches()
                ? (part.group(1).equalsIgnoreCase("word") ? withoutLastWord(last) : withoutLastSentence(last))
                : swap(last, remove.group(1), "");
        return result == null ? null : new SpokenEdit(result, null, null);
    }

    /** [cleaned] without the "scratch that" the cleanup model may have left at its start. */
    static String withoutTakeBack(final String cleaned) {
        return TAKE_BACK.matcher(cleaned).replaceFirst("");
    }

    private static final int MOST_WORDS = 20;
    private static final Pattern MAYBE = Pattern.compile("^\\s*(?:"
            + "actually\\b"
            + "|(?:no|wait|sorry|oops)\\s*[,.!]"
            + "|(?:no|wait|sorry|oops)\\s+(?:no|wait|make|change|i mean|i meant|it'?s|not)\\b"
            + "|i mean(?:t)?\\b"
            + "|(?:make|change) (?:it|that|this|the)\\b"
            + "|(?:change|replace|swap|switch)\\s.+\\s(?:to|with|for)\\s"
            + "|instead\\b|correction\\b|or rather\\b"
            + "|not .+, )", I);

    /** Whether [said] may be about the dictation before it, so the user is asked. */
    static boolean mayCorrect(final String said) {
        return said.trim().split("\\s+").length <= MOST_WORDS && MAYBE.matcher(said).find();
    }

    /** Whether [result], from [last] and [said] together, took the correction in rather than repeat it. */
    static boolean tookIn(final String result, final String said) {
        final List<Word> all = words(result);
        final List<Word> again = words(said);
        for (int i = 0; i + again.size() <= all.size(); i++) if (matches(all, i, again)) return false;
        return !again.isEmpty();
    }

    // ---- Words ----

    private static final class Word {
        final int start, end;
        final String plain;

        Word(final int start, final int end, final String plain) {
            this.start = start;
            this.end = end;
            this.plain = plain;
        }
    }

    private static final Pattern WORD = Pattern.compile("\\d+(?::\\d\\d)?|[\\p{L}\\p{N}]+(?:['’][\\p{L}]+)*");
    private static final List<String> SMALL = Arrays.asList(("zero one two three four five six seven eight nine ten "
            + "eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen").split(" "));
    private static final List<String> TENS = Arrays.asList("twenty thirty forty fifty sixty seventy eighty ninety".split(" "));
    private static final Map<String, Integer> NUMBERS = new HashMap<>();
    static {
        for (int i = 0; i < SMALL.size(); i++) NUMBERS.put(SMALL.get(i), i);
        for (int i = 0; i < TENS.size(); i++) NUMBERS.put(TENS.get(i), 20 + 10 * i);
    }

    /** The words of [text]; numbers are the same however they are written: three, 3 and 3:00. */
    private static List<Word> words(final String text) {
        final List<Word> out = new ArrayList<>();
        final Matcher m = WORD.matcher(text);
        while (m.find()) {
            String plain = m.group().toLowerCase(Locale.ROOT).replaceAll("['’]", "").replaceFirst(":00$", "");
            final Integer number = NUMBERS.get(plain);
            if (number != null) plain = number.toString();
            out.add(new Word(m.start(), m.end(), plain));
        }
        return out;
    }

    private static boolean matches(final List<Word> all, final int at, final List<Word> wanted) {
        for (int i = 0; i < wanted.size(); i++) if (!all.get(at + i).plain.equals(wanted.get(i).plain)) return false;
        return true;
    }

    /** [last] with every [old] as [now], or null if it isn't in there. An empty [now] takes it out. */
    private static String swap(final String last, final String old, final String now) {
        final List<Word> wanted = words(old);
        if (wanted.isEmpty()) return null;
        final List<Word> all = words(last);
        final StringBuilder out = new StringBuilder();
        int from = 0;
        boolean found = false;
        for (int i = 0; i + wanted.size() <= all.size(); i++) {
            if (!matches(all, i, wanted)) continue;
            final int start = all.get(i).start;
            final int end = all.get(i + wanted.size() - 1).end;
            out.append(last, from, start).append(like(last.substring(start, end), now, startsSentence(last, start)));
            from = end;
            i += wanted.size() - 1;
            found = true;
        }
        if (!found) return null;
        out.append(last.substring(from));
        return now.isEmpty() ? tidy(out.toString(), last) : out.toString();
    }

    /** [now] written the way [old] was: a digit for a digit, a capital where a sentence starts. */
    private static String like(final String old, final String now, final boolean first) {
        final Integer number = NUMBERS.get(now.toLowerCase(Locale.ROOT));
        if (number != null && old.matches("\\d+(:\\d\\d)?")) return number + (old.contains(":") ? ":00" : "");
        if (now.isEmpty()) return now;
        final char initial = now.charAt(0);
        return first && Character.isLowerCase(initial) ? Character.toUpperCase(initial) + now.substring(1) : now;
    }

    private static boolean startsSentence(final String text, final int at) {
        final String before = text.substring(0, at).trim();
        // The first word keeps the capital it has, or has not, in the middle of the user's own text.
        return before.isEmpty() ? Character.isUpperCase(text.charAt(at)) : ".!?".indexOf(before.charAt(before.length() - 1)) >= 0;
    }

    /** After taking words out: no double spaces, and no space before punctuation. */
    private static String tidy(final String text, final String last) {
        String t = text.replaceAll("[ \\t]{2,}", " ").replaceAll(" +([,.!?;:])", "$1").replaceAll(",([.!?])", "$1");
        if (words(t).isEmpty()) return "";
        if (!last.endsWith(" ")) t = t.replaceFirst("\\s+$", "");
        if (!last.startsWith(" ")) t = t.replaceFirst("^[ ,;]+", "");
        final Matcher start = Pattern.compile("(^|[.!?]\\s+)(\\p{Ll})").matcher(t.trim());
        final int lead = t.length() - t.replaceFirst("^\\s+", "").length();
        final boolean capital = Character.isUpperCase(last.trim().charAt(0));
        final StringBuilder out = new StringBuilder(t);
        while (start.find()) {
            if (start.start(2) == 0 && !capital) continue;
            final int at = lead + start.start(2);
            out.setCharAt(at, Character.toUpperCase(out.charAt(at)));
        }
        return out.toString();
    }

    private static String withoutLastSentence(final String text) {
        final String body = text.replaceFirst("\\s+$", "");
        final Matcher m = Pattern.compile("[.!?…]+[\"”)]*\\s+").matcher(body);
        int cut = 0;
        while (m.find()) cut = m.end();
        return body.substring(0, cut).replaceFirst("\\s+$", "");
    }

    private static String withoutLastWord(final String text) {
        final List<Word> all = words(text);
        if (all.isEmpty()) return null;
        final Word last = all.get(all.size() - 1);
        return tidy(text.substring(0, last.start) + text.substring(last.end), text);
    }
}
