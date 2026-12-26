package dev.flowtype.ime;

import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Clipboard history (docs/phases/phase-5.md, task 2): listens for copied text while the setting is
 * on, and keeps it in a {@link ClipHistory}. Off by default; turning it off forgets everything, as
 * does the end of the keyboard's process.
 */
public final class ClipboardWatcher {
    public static final String PREF = "flow_clipboard_history";
    /** ClipDescription.EXTRA_IS_SENSITIVE, which has a name only from Android 13. */
    private static final String SENSITIVE = "android.content.extra.IS_SENSITIVE";

    private final Context mContext;
    private final BooleanSupplier mInPrivateField;
    private final ClipHistory mHistory = new ClipHistory();
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mOnChanged;
    private final Runnable mForgetOld = this::forgetOld;
    private final ClipboardManager.OnPrimaryClipChangedListener mOnCopied = this::onCopied;
    // SharedPreferences keeps listeners weakly, so this reference must live here.
    private final SharedPreferences.OnSharedPreferenceChangeListener mOnSetting = (prefs, key) -> {
        if (key == null || PREF.equals(key)) update();
    };
    private SharedPreferences mPrefs;
    private boolean mOn;

    /** [onChanged] runs after a text was copied or forgotten. */
    public ClipboardWatcher(final Context context, final BooleanSupplier inPrivateField,
            final Runnable onChanged) {
        mContext = context;
        mOnChanged = onChanged;
        mInPrivateField = inPrivateField;
    }

    /** Starts following the setting; again after the first unlock, when it can first be read. */
    public void start() {
        if (mPrefs != null) mPrefs.unregisterOnSharedPreferenceChangeListener(mOnSetting);
        mPrefs = FlowPrefs.get(mContext);
        mPrefs.registerOnSharedPreferenceChangeListener(mOnSetting);
        update();
    }

    public void stop() {
        if (mPrefs != null) mPrefs.unregisterOnSharedPreferenceChangeListener(mOnSetting);
        mPrefs = null;
        update();
    }

    private void update() {
        final boolean on = mPrefs != null && mPrefs.getBoolean(PREF, false);
        if (on == mOn) return;
        mOn = on;
        final ClipboardManager clipboard = mContext.getSystemService(ClipboardManager.class);
        if (on) {
            clipboard.addPrimaryClipChangedListener(mOnCopied);
        } else {
            clipboard.removePrimaryClipChangedListener(mOnCopied);
            clear();
        }
    }

    /**
     * Whether the history can be opened: the setting is on and the phone is unlocked. The keyboard
     * also shows on the lock screen, to answer a message, and there anyone could be looking.
     */
    public boolean isOffered() {
        return mOn && !mContext.getSystemService(KeyguardManager.class).isDeviceLocked();
    }

    /**
     * Whether the suggestion bar shows in a field without suggestions, for pasting alone: in web
     * address fields, where copied links go, with anything to paste, and in others with a text that
     * fits ({@link PasteOffer}).
     */
    static boolean opensBar(final int inputType, final List<String> texts) {
        final int kind = inputType & (InputType.TYPE_MASK_CLASS | InputType.TYPE_MASK_VARIATION);
        return kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI)
                ? !texts.isEmpty() : PasteOffer.find(inputType, texts) != null;
    }

    public boolean opensBar(final EditorInfo field) {
        return field != null && isOffered() && opensBar(field.inputType, texts());
    }

    /** The copied text that is what [field] asks for, to paste with one tap, or null. */
    public String offerFor(final EditorInfo field) {
        return field != null && isOffered() ? PasteOffer.find(field.inputType, texts()) : null;
    }

    public List<String> texts() {
        return mHistory.texts(SystemClock.elapsedRealtime());
    }

    public void remove(final String text) {
        mHistory.remove(text);
    }

    public void clear() {
        mHistory.clear();
        mHandler.removeCallbacks(mForgetOld);
        mOnChanged.run();
    }

    private void onCopied() {
        final ClipboardManager clipboard = mContext.getSystemService(ClipboardManager.class);
        final ClipDescription about = clipboard.getPrimaryClipDescription();
        if (about == null) {
            mHistory.clipboardEmptied();
            mOnChanged.run();
            return;
        }
        final boolean sensitive = about.getExtras() != null
                && about.getExtras().getBoolean(SENSITIVE, false);
        final boolean privateField = mInPrivateField.getAsBoolean();
        CharSequence text = null;
        // What may not be kept isn't even read.
        if (!sensitive && !privateField) {
            final ClipData clip = clipboard.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) text = clip.getItemAt(0).getText();
            if (text != null && text.length() == 0) {
                mHistory.clipboardEmptied();
                mOnChanged.run();
                return;
            }
        }
        mHistory.copied(text, sensitive, privateField, SystemClock.elapsedRealtime());
        forgetOld();
    }

    private void forgetOld() {
        final long now = SystemClock.elapsedRealtime();
        mHistory.forgetOld(now);
        mHandler.removeCallbacks(mForgetOld);
        final long next = mHistory.nextForgetIn(now);
        if (next >= 0) mHandler.postDelayed(mForgetOld, next);
        mOnChanged.run();
    }
}
