package dev.flowtype.ime;

/**
 * Chooses between the text an editor reports before the cursor and the keyboard's own copy.
 *
 * <p>Some editors, Jetpack Compose's text fields among them, apply the edits of a batch only when
 * the batch ends, so inside a batch they report the text as it was before the keyboard's own
 * edits. The keyboard's copy is then the current one.
 */
public final class EditorText {
    private EditorText() {}

    /**
     * Returns {@code fromEditor} when its end agrees with {@code ours}, otherwise {@code ours}.
     * Either may hold only the last part of the text, so only the overlap is compared.
     */
    public static CharSequence currentBeforeCursor(final CharSequence fromEditor, final String ours) {
        if (ours.isEmpty()) return fromEditor;
        final String editor = fromEditor.toString();
        final boolean agree = ours.length() <= editor.length()
                ? editor.endsWith(ours)
                : ours.endsWith(editor);
        return agree ? fromEditor : ours;
    }
}
