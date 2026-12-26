package dev.flowtype.ime;

import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.CorrectionInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;

/**
 * The translator's own text field (docs/phases/phase-8.md, task 2). While the translator is open,
 * LatinIME edits this instead of the app's field, so autocorrect, suggestions and swiping work in it
 * as anywhere. The text is only ever here, in memory. Main thread only.
 */
public final class TranslatorBox implements InputConnection {
    public interface Listener {
        /** After an edit or a batch of them, with the cursor before and after, as an app reports it. */
        void onBoxChanged(TranslatorBox box, boolean textChanged, int oldStart, int oldEnd);
    }

    /** Where the cursor goes a line up or down, as only the view knows how the text wraps. */
    public interface Lines {
        int offsetInNextLine(int offset, boolean up);
    }

    private static final int NONE = -1;

    private final StringBuilder mText = new StringBuilder();
    private final Listener mListener;
    private Lines mLines;
    private int mStart;
    private int mEnd;
    private int mComposingStart = NONE;
    private int mComposingEnd = NONE;

    private int mBatches;
    private boolean mTextChanged;
    private boolean mChanged;
    private int mReportedStart;
    private int mReportedEnd;

    public TranslatorBox(final Listener listener) {
        mListener = listener;
    }

    public void setLines(final Lines lines) {
        mLines = lines;
    }

    public String text() {
        return mText.toString();
    }

    public int selectionStart() {
        return mStart;
    }

    public int selectionEnd() {
        return mEnd;
    }

    /** The word being typed, or -1 for none. */
    public int composingStart() {
        return mComposingStart;
    }

    public int composingEnd() {
        return mComposingEnd;
    }

    /** Puts [text] in place of everything, with the cursor at its end. */
    public void setText(final String text) {
        mText.setLength(0);
        mText.append(text);
        mTextChanged = true;
        noComposing();
        select(text.length(), text.length());
        changed();
    }

    /** [text] as inserted after [before], the app's last character: with a space between two words. */
    public static String spaced(final CharSequence before, final String text) {
        if (before == null || before.length() == 0 || text.isEmpty()) return text;
        final char last = before.charAt(before.length() - 1);
        final int first = text.codePointAt(0);
        final boolean words = (Character.isLetterOrDigit(last) || ".,!?;:)".indexOf(last) >= 0)
                && (Character.isLetterOrDigit(first) || "¿¡".indexOf(first) >= 0);
        // Chinese and Japanese are written without spaces.
        return words && !Character.isIdeographic(first) && !Character.isIdeographic(last) ? " " + text : text;
    }

    private int first() {
        return Math.min(mStart, mEnd);
    }

    private int last() {
        return Math.max(mStart, mEnd);
    }

    private int within(final int offset) {
        return Math.max(0, Math.min(offset, mText.length()));
    }

    private void select(final int start, final int end) {
        mStart = within(start);
        mEnd = within(end);
    }

    private void noComposing() {
        mComposingStart = NONE;
        mComposingEnd = NONE;
    }

    private void changed() {
        mChanged = true;
        if (mBatches > 0) return;
        final boolean textChanged = mTextChanged;
        final int oldStart = mReportedStart;
        final int oldEnd = mReportedEnd;
        mChanged = false;
        mTextChanged = false;
        mReportedStart = mStart;
        mReportedEnd = mEnd;
        mListener.onBoxChanged(this, textChanged, oldStart, oldEnd);
    }

    /** Takes the place of the word being typed, or else of the selection. */
    private void replace(final CharSequence text, final int newCursorPosition, final boolean composing) {
        final int from = mComposingStart != NONE ? mComposingStart : first();
        final int to = mComposingStart != NONE ? mComposingEnd : last();
        mText.replace(from, to, text.toString());
        mTextChanged = true;
        final int end = from + text.length();
        if (composing && text.length() > 0) {
            mComposingStart = from;
            mComposingEnd = end;
        } else {
            noComposing();
        }
        final int cursor = newCursorPosition > 0 ? end + newCursorPosition - 1 : from + newCursorPosition;
        select(cursor, cursor);
        changed();
    }

    private void delete(final int from, final int to) {
        if (from >= to) return;
        mText.delete(from, to);
        mTextChanged = true;
        mStart = afterDelete(mStart, from, to);
        mEnd = afterDelete(mEnd, from, to);
        if (mComposingStart != NONE) {
            mComposingStart = afterDelete(mComposingStart, from, to);
            mComposingEnd = afterDelete(mComposingEnd, from, to);
            if (mComposingStart == mComposingEnd) noComposing();
        }
    }

    private static int afterDelete(final int offset, final int from, final int to) {
        return offset <= from ? offset : offset >= to ? offset - (to - from) : from;
    }

    // ---- What LatinIME asks and tells. ----

    @Override
    public CharSequence getTextBeforeCursor(final int n, final int flags) {
        return mText.substring(Math.max(0, first() - Math.max(0, n)), first());
    }

    @Override
    public CharSequence getTextAfterCursor(final int n, final int flags) {
        // Not last() + n, which a large n takes past the largest number.
        return mText.substring(last(), last() + Math.min(Math.max(0, n), mText.length() - last()));
    }

    @Override
    public CharSequence getSelectedText(final int flags) {
        return mStart == mEnd ? null : mText.substring(first(), last());
    }

    @Override
    public int getCursorCapsMode(final int reqModes) {
        return TextUtils.getCapsMode(mText, first(), reqModes);
    }

    @Override
    public ExtractedText getExtractedText(final ExtractedTextRequest request, final int flags) {
        final ExtractedText all = new ExtractedText();
        all.text = text();
        all.partialStartOffset = NONE;
        all.partialEndOffset = NONE;
        all.selectionStart = mStart;
        all.selectionEnd = mEnd;
        return all;
    }

    @Override
    public boolean setComposingText(final CharSequence text, final int newCursorPosition) {
        replace(text, newCursorPosition, true);
        return true;
    }

    @Override
    public boolean commitText(final CharSequence text, final int newCursorPosition) {
        replace(text, newCursorPosition, false);
        return true;
    }

    @Override
    public boolean setComposingRegion(final int start, final int end) {
        noComposing();
        final int from = within(Math.min(start, end));
        final int to = within(Math.max(start, end));
        if (from < to) {
            mComposingStart = from;
            mComposingEnd = to;
        }
        changed();
        return true;
    }

    @Override
    public boolean finishComposingText() {
        noComposing();
        changed();
        return true;
    }

    /** As Android's own fields do, this spares the selection and the word being typed. */
    @Override
    public boolean deleteSurroundingText(final int beforeLength, final int afterLength) {
        final int from = mComposingStart != NONE ? Math.min(first(), mComposingStart) : first();
        final int to = mComposingStart != NONE ? Math.max(last(), mComposingEnd) : last();
        delete(to, to + Math.min(Math.max(0, afterLength), mText.length() - to));
        delete(from - Math.min(Math.max(0, beforeLength), from), from);
        changed();
        return true;
    }

    @Override
    public boolean deleteSurroundingTextInCodePoints(final int beforeLength, final int afterLength) {
        final int before = Math.min(beforeLength, mText.codePointCount(0, first()));
        final int after = Math.min(afterLength, mText.codePointCount(last(), mText.length()));
        return deleteSurroundingText(first() - mText.offsetByCodePoints(first(), -before),
                mText.offsetByCodePoints(last(), after) - last());
    }

    @Override
    public boolean setSelection(final int start, final int end) {
        if (start < 0 || end < 0 || start > mText.length() || end > mText.length()) return true;
        select(start, end);
        changed();
        return true;
    }

    @Override
    public boolean sendKeyEvent(final KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) key(event.getKeyCode());
        return true;
    }

    /** The keys LatinIME sends as keys: arrows, digits, enter and a backspace now and then. */
    void key(final int code) {
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            replace(String.valueOf((char) ('0' + code - KeyEvent.KEYCODE_0)), 1, false);
            return;
        }
        switch (code) {
            case KeyEvent.KEYCODE_ENTER:
                replace("\n", 1, false);
                return;
            case KeyEvent.KEYCODE_DEL:
                if (mStart != mEnd) {
                    delete(first(), last());
                } else if (mStart > 0) {
                    delete(mText.offsetByCodePoints(mStart, -1), mStart);
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                moveTo(mStart != mEnd ? first() : mStart == 0 ? 0 : mText.offsetByCodePoints(mStart, -1));
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                moveTo(mStart != mEnd ? last() : mStart == mText.length() ? mStart
                        : mText.offsetByCodePoints(mStart, 1));
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                final boolean up = code == KeyEvent.KEYCODE_DPAD_UP;
                moveTo(mLines != null ? mLines.offsetInNextLine(up ? first() : last(), up)
                        : up ? 0 : mText.length());
                break;
            default:
                return;
        }
        changed();
    }

    private void moveTo(final int offset) {
        select(offset, offset);
    }

    @Override
    public boolean beginBatchEdit() {
        mBatches++;
        return true;
    }

    @Override
    public boolean endBatchEdit() {
        if (mBatches > 0) mBatches--;
        if (mBatches == 0 && mChanged) changed();
        return mBatches > 0;
    }

    @Override
    public boolean commitCompletion(final CompletionInfo text) {
        return false;
    }

    /** Only tells the field to flash the corrected word; the text itself comes by commitText. */
    @Override
    public boolean commitCorrection(final CorrectionInfo correctionInfo) {
        return true;
    }

    @Override
    public boolean performEditorAction(final int editorAction) {
        return false;
    }

    @Override
    public boolean performContextMenuAction(final int id) {
        return false;
    }

    @Override
    public boolean clearMetaKeyStates(final int states) {
        return true;
    }

    @Override
    public boolean reportFullscreenMode(final boolean enabled) {
        return true;
    }

    @Override
    public boolean performPrivateCommand(final String action, final Bundle data) {
        return false;
    }

    @Override
    public boolean requestCursorUpdates(final int cursorUpdateMode) {
        return false;
    }

    @Override
    public Handler getHandler() {
        return null;
    }

    @Override
    public void closeConnection() {}

    @Override
    public boolean commitContent(final InputContentInfo inputContentInfo, final int flags,
            final Bundle opts) {
        return false;
    }
}
