package dev.flowtype.ime;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;

import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

import com.android.inputmethod.accessibility.AccessibilityUtils;
import com.android.inputmethod.latin.R;

/** What the keyboard's own views do for TalkBack and other screen readers (docs/ACCESSIBILITY.md). */
public final class ScreenReader {
    private static final int TONE_MS = 120;
    private static final int TONE_VOLUME = 60;

    private ScreenReader() {}

    /**
     * Whether the user explores by touch: a finger on a key hears it, and lifting it types. For the
     * keyboard's own views; false until the keyboard has started, so the settings ask with a context.
     */
    public static boolean isOn() {
        return AccessibilityUtils.getInstance().isTouchExplorationEnabled();
    }

    /** The same, asked of Android directly: the settings can be open before the keyboard ever was. */
    public static boolean isOn(final Context context) {
        final AccessibilityManager manager = context.getSystemService(AccessibilityManager.class);
        return manager != null && manager.isEnabled() && manager.isTouchExplorationEnabled();
    }

    /** Speaks [text]. Nothing is kept or logged. */
    public static void say(final View view, final CharSequence text) {
        if (view == null || !isOn() || text.length() == 0) return;
        view.announceForAccessibility(text);
    }

    /** Names what opens in the keyboard's place, which is spoken when it shows. */
    public static void namePane(final View view, final int title) {
        ViewCompat.setAccessibilityPaneTitle(view, view.getContext().getString(title));
    }

    /** What a double tap, and a double tap and hold, do: "Double-tap to ...". 0 leaves one alone. */
    public static void nameActions(final View view, final int click, final int longClick) {
        name(view, AccessibilityActionCompat.ACTION_CLICK, click);
        name(view, AccessibilityActionCompat.ACTION_LONG_CLICK, longClick);
    }

    /** Says that [view] is a button or a menu, for one drawn as plain text. Keeps {@link #nameActions}. */
    public static void actAs(final View view, final Class<? extends View> kind) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(final View host,
                    final android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(kind.getName());
            }
        });
    }

    /** A title that a screen reader can jump between. */
    public static void heading(final View view) {
        ViewCompat.setAccessibilityHeading(view, true);
    }

    /** Takes back what {@link #nameActions} gave a long click, for a view used again. */
    public static void noLongClick(final View view) {
        ViewCompat.replaceAccessibilityAction(view, AccessibilityActionCompat.ACTION_LONG_CLICK, null, null);
    }

    private static void name(final View view, final AccessibilityActionCompat action, final int label) {
        if (label == 0) return;
        ViewCompat.replaceAccessibilityAction(view, action, view.getContext().getString(label), null);
    }

    /** Hides [view] from screen readers while something else is drawn in its place. */
    public static void cover(final View view, final boolean covered) {
        view.setImportantForAccessibility(covered
                ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    /** The same for everything around [top], which lies over it. */
    public static void coverAround(final View top, final boolean covered) {
        final ViewGroup parent = (ViewGroup) top.getParent();
        for (int i = 0; i < parent.getChildCount(); i++) {
            if (parent.getChildAt(i) != top) cover(parent.getChildAt(i), covered);
        }
    }

    /**
     * A short tone as the microphone opens and closes. Words would be heard by the microphone too,
     * and TalkBack keeps quiet while it is on.
     */
    static void tone(final boolean opens) {
        if (!isOn()) return;
        final ToneGenerator tones;
        try {
            tones = new ToneGenerator(AudioManager.STREAM_ACCESSIBILITY, TONE_VOLUME);
        } catch (final RuntimeException noAudio) {
            return;
        }
        tones.startTone(opens ? ToneGenerator.TONE_PROP_BEEP : ToneGenerator.TONE_PROP_BEEP2, TONE_MS);
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(tones::release, 4 * TONE_MS);
    }

    /** Speaks what dictation did, as text only it knows about is easily missed. */
    public static void dictation(final View view, final Dictation.Said said, final String text,
            final boolean mayRead) {
        if (view == null || !isOn()) return;
        if (said == Dictation.Said.LISTENING || said == Dictation.Said.HEARD) {
            tone(said == Dictation.Said.LISTENING);
        }
        final int words = words(said);
        if (words == 0) return;
        say(view, view.getContext().getString(words, mayRead ? text.trim() : ""));
    }

    static int words(final Dictation.Said said) {
        switch (said) {
            case HEARD: return R.string.flow_dictation_busy;
            case WORKING_IN: return R.string.flow_said_working_in;
            case NOTHING: return R.string.flow_said_nothing;
            case ADDED: return R.string.flow_said_added;
            case CLEANED: return R.string.flow_said_cleaned;
            case CHANGED: return R.string.flow_said_changed;
            case PUT_BACK: return R.string.flow_said_put_back;
            case DELETED: return R.string.flow_said_deleted;
            case MAY_EDIT: return R.string.flow_said_may_edit;
            case STOPPED: return R.string.flow_said_stopped;
            case CLOSED: return R.string.flow_said_closed;
            default: return 0; // LISTENING has a tone
        }
    }
}
