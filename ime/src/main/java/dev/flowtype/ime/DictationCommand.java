package dev.flowtype.ime;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A dictation that is a command and nothing else (docs/phases/phase-4.md, task 6). Matched by fixed
 * rules, never by the cleanup model; with any other word it is text. The ways to say one are few,
 * but an "um" or a "please" around them does not make them text (the owner's dictations, 2026-12-25,
 * docs/phases/phase-11.md).
 */
enum DictationCommand {
    /** Takes the last dictation out of the field. */
    DELETE,
    /** Puts back what was said before the cleanup, or a dictation that was deleted. */
    UNDO;

    /** The command [text] is, or null. The speech model adds capitals and punctuation. */
    static DictationCommand of(final String text) {
        final String words = text.toLowerCase(Locale.ROOT).replaceAll("[\\s.,!?…;:-]+", " ").trim();
        final Matcher m = COMMAND.matcher(words);
        if (!m.matches()) return null;
        return m.group(1) != null ? DELETE : UNDO;
    }

    /** Said before or after a command without meaning anything. */
    private static final String BEFORE = "(?:(?:um|uh|er|hmm|oh|ok|okay|so|and|no|wait|actually|sorry|please|now|just|can you|could you) )*";
    private static final String AFTER = "(?: (?:please|now|for me|again))*";
    private static final Pattern COMMAND = Pattern.compile(BEFORE + "(?:"
            + "((?:delete|erase|remove|scratch|clear) (?:all of |all )?(?:that|this))"
            + "|(undo(?: that| this)?|bring that back|put that back)"
            + ")" + AFTER);
}
