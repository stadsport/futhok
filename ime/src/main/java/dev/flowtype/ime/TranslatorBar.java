package dev.flowtype.ime;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Layout;
import android.text.InputType;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.ScrollingMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.LocaleSpan;
import android.text.style.UnderlineSpan;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import com.android.inputmethod.latin.R;

import java.util.Locale;

import dev.flowtype.voice.client.VoiceProtocol.Translation;

/**
 * The translator above the suggestions (docs/phases/phase-8.md): two language menus with a swap
 * button between them, the text that is typed, and its translation, each with a speaker to its left
 * ({@link TranslatorSpeaker}). On a wide keyboard the texts are side by side, each under its language;
 * on a narrow one the translation is below.
 */
public final class TranslatorBar extends LinearLayout {
    public interface Listener {
        void onInsertTranslation(String text);
        void onCloseTranslator();
        /** The X was pressed with a text in the box: empty it. */
        void onClearTranslator();
        void onSwapLanguages();
        /** [language] was picked in the left or the right menu. */
        void onPickLanguage(boolean left, String language);
        /** The user wants to type in the box, before the cursor goes where they tapped. */
        void onTouchBox();
        /** A speaker was tapped, for this text on its side. */
        void onSpeak(boolean left, String text);
    }

    /** The switch in Settings. Off unless turned on. */
    public static final String PREF = "flow_translator";
    /** In a field's privateImeOptions, on this app's own screens in debug builds: offered without the switch. */
    public static final String OPTION = "dev.flowtype.translator";
    private static final int MAX_LINES = 3;
    /** From this width on the two texts are side by side. */
    private static final int WIDE_DP = 560;
    /** The app may take this long to report an edit by the keyboard. */
    private static final long APP_EDIT_MS = 1_000;
    private static final int PRESSED = 0x33808080;

    private final TextView mFrom;
    private final TextView mTo;
    private final ImageButton mSpeakFrom;
    private final ImageButton mSpeakTo;
    private final LinearLayout mTexts;
    private final LinearLayout mTyped;
    private final LinearLayout mTranslated;
    private final BoxView mBox;
    private final TextView mResult;
    private final TextView mNote;
    private final TextView mInsert;
    private final ImageButton mCloseBelow;
    private final ImageButton mCloseBeside;
    private final TranslatorClose mClose = new TranslatorClose();
    private final int mTextColor;
    private final int mDimColor;
    private boolean mWide;
    private Listener mListener;
    private String mTranslation = "";
    private PopupWindow mMenu;
    /** For a screen reader: what to say once the typing has stopped, and when the text last changed. */
    private CharSequence mToSay = "";
    private long mChangedAt;
    private final Runnable mSay = () -> ScreenReader.say(this, mToSay);
    /** Longer than {@link TranslatorRequests#PAUSE_MS}: finding a key by touch takes a while. */
    static final long SAY_AFTER_MS = 2_000;

    public TranslatorBar(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        final TypedArray strip = context.obtainStyledAttributes(null, R.styleable.SuggestionStripView,
                R.attr.suggestionStripViewStyle, R.style.SuggestionStripView);
        mTextColor = strip.getColor(R.styleable.SuggestionStripView_colorAutoCorrect, Color.WHITE);
        mDimColor = strip.getColor(R.styleable.SuggestionStripView_colorSuggested, Color.GRAY);
        strip.recycle();

        final LinearLayout menus = new LinearLayout(context);
        menus.setGravity(Gravity.CENTER_VERTICAL);
        menus.setPadding(dp(8), dp(4), dp(8), 0);
        mFrom = menu(true);
        mTo = menu(false);
        mSpeakFrom = speaker(true);
        mSpeakTo = speaker(false);
        final View swap = icon(R.drawable.flow_ic_swap, R.string.flow_translator_swap);
        swap.setOnClickListener(v -> mListener.onSwapLanguages());
        menus.addView(mFrom, new LayoutParams(0, dp(40), 1));
        menus.addView(swap, new LayoutParams(dp(48), dp(40)));
        menus.addView(mTo, new LayoutParams(0, dp(40), 1));
        addView(menus, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mBox = new BoxView(context, KeyboardStyle.accentColor(context), mTextColor, mDimColor,
                () -> mListener.onTouchBox());
        mResult = new TextView(context);
        for (final TextView view : new TextView[] { mBox, mResult }) {
            style(view, 16);
            view.setMaxLines(MAX_LINES);
            view.setMinHeight(dp(36));
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(2), dp(4), dp(8), dp(4));
        }
        // A long translation is read before it is inserted, so it scrolls.
        mResult.setMovementMethod(ScrollingMovementMethod.getInstance());
        mResult.setVerticalFadingEdgeEnabled(true);
        mResult.setFocusable(false);
        mNote = new TextView(context);
        style(mNote, 12);
        mNote.setText(R.string.flow_translator_check);
        mNote.setTextColor(KeyboardStyle.accentColor(context));
        mNote.setPadding(dp(2), 0, dp(8), dp(6));

        mInsert = new TextView(context);
        style(mInsert, 14);
        mInsert.setText(R.string.flow_translator_insert);
        mInsert.setSingleLine(true);
        ScreenReader.actAs(mInsert, android.widget.Button.class);
        mInsert.setGravity(Gravity.CENTER);
        mInsert.setBackground(pill(KeyboardStyle.accentColor(context), dp(3)));
        mInsert.setPadding(dp(16), 0, dp(16), 0);
        mInsert.setOnClickListener(v -> {
            mBox.mSaid = ""; // "Inserted" says enough: not also that the box was emptied
            mListener.onInsertTranslation(mTranslation);
        });
        mCloseBelow = closeButton();
        mCloseBeside = closeButton();

        final LinearLayout result = new LinearLayout(context);
        result.setOrientation(VERTICAL);
        result.addView(mResult, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        result.addView(mNote, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        mTyped = cell(mSpeakFrom, mBox);
        mTyped.addView(mCloseBelow, new LayoutParams(dp(48), dp(36)));
        mTranslated = cell(mSpeakTo, result);
        mTranslated.addView(mInsert, new LayoutParams(LayoutParams.WRAP_CONTENT, dp(38)));
        mTranslated.addView(mCloseBeside, new LayoutParams(dp(48), dp(36)));
        mTexts = new LinearLayout(context);
        mTexts.setPadding(0, 0, dp(8), dp(2));
        mTexts.addView(mTyped);
        mTexts.addView(mTranslated);
        addView(mTexts, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        arrange(false);
        ScreenReader.namePane(this, R.string.flow_translator);
        setVisibility(GONE);
    }

    private void arrange(final boolean wide) {
        mWide = wide;
        mTexts.setOrientation(wide ? HORIZONTAL : VERTICAL);
        for (final View cell : new View[] { mTyped, mTranslated }) {
            cell.setLayoutParams(wide ? new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1)
                    : new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
        // Past half the swap button, so the translation starts where its menu does.
        mTranslated.setPadding(wide ? dp(24) : 0, 0, 0, 0);
        mCloseBelow.setVisibility(wide ? GONE : VISIBLE);
        mCloseBeside.setVisibility(wide ? VISIBLE : GONE);
    }

    @Override
    protected void onMeasure(final int widthSpec, final int heightSpec) {
        // The keyboard's width, not the screen's: the user can make it narrower.
        final boolean wide = MeasureSpec.getSize(widthSpec) >= dp(WIDE_DP);
        if (wide != mWide) arrange(wide);
        super.onMeasure(widthSpec, heightSpec);
    }

    /** Whether the field asks for the translator, which only this app's own test screen does. */
    public static boolean opensIn(final EditorInfo info, final String ownPackage, final boolean debug) {
        return debug && info != null && OPTION.equals(info.privateImeOptions)
                && ownPackage.equals(info.packageName);
    }

    /** What the box looks like to LatinIME: a field for sentences, as private as the app's own. */
    public static EditorInfo boxInfo(final EditorInfo app, final String ownPackage,
            final boolean english) {
        final EditorInfo info = new EditorInfo();
        info.packageName = ownPackage;
        info.fieldName = "translator";
        // The dictionary is English: it would turn other languages' words into English ones.
        info.inputType = EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE
                | EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (english ? EditorInfo.TYPE_TEXT_FLAG_AUTO_CORRECT : EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        info.imeOptions = EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_ENTER_ACTION
                | (app.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        // Other languages and test sentences don't belong in the user's learned words.
        if (!english || OPTION.equals(app.privateImeOptions)) {
            info.imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        }
        return info;
    }

    /** Whether the button belongs in this field: one for text, not for secrets, addresses or numbers. */
    public static boolean fits(final EditorInfo info) {
        if (info == null || (info.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        return switch (info.inputType & InputType.TYPE_MASK_VARIATION) {
            case InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI,
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                    InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> false;
            default -> true;
        };
    }

    public void setListener(final Listener listener) {
        mListener = listener;
    }

    public void open(final TranslatorBox box, final TranslatorLanguages languages) {
        mBox.mShown = box;
        mBox.mSaid = box.text();
        mClose.reset();
        box.setLines(mBox::offsetInNextLine);
        setLanguages(languages);
        setSpeakers(TranslatorSpeaker.State.LOADING, TranslatorSpeaker.State.LOADING);
        setTyping(true);
        setVisibility(VISIBLE);
        showNothing();
        refresh();
    }

    /** Whether the box is typed in, which its blinking cursor shows, or the app's field. */
    public void setTyping(final boolean typing) {
        mBox.setTyping(typing);
    }

    /**
     * Whether a cursor that moved in the app's field says that the user tapped there: not right after
     * an edit by the keyboard, nor when the app emptied the field, as after sending a message.
     */
    public static boolean isTapInApp(final long msSinceEdit, final boolean appIsEmpty) {
        return msSinceEdit > APP_EDIT_MS && !appIsEmpty;
    }

    public void close() {
        dismissMenu();
        setTyping(false);
        setVisibility(GONE);
        mBox.mShown = null;
        mBox.mSaid = "";
        mBox.setText("");
        mClose.reset();
        showNothing();
        mToSay = "";
    }

    public void setLanguages(final TranslatorLanguages languages) {
        dismissMenu();
        name(mFrom, languages.from, R.string.flow_translator_from);
        name(mTo, languages.to, R.string.flow_translator_to);
    }

    private void name(final TextView menu, final String language, final int description) {
        final String name = getContext().getString(TranslatorLanguages.name(language));
        menu.setText(name);
        menu.setTag(language);
        menu.setContentDescription(getContext().getString(description, name));
    }

    /** What each speaker does when tapped. Dimmed is one without a voice, which then says so. */
    public void setSpeakers(final TranslatorSpeaker.State left, final TranslatorSpeaker.State right) {
        show(mSpeakFrom, left, mFrom.getText());
        show(mSpeakTo, right, mTo.getText());
    }

    private void show(final ImageButton speaker, final TranslatorSpeaker.State state,
            final CharSequence language) {
        final boolean speaking = state == TranslatorSpeaker.State.SPEAKING;
        final boolean none = state == TranslatorSpeaker.State.NO_VOICE;
        speaker.setImageResource(speaking ? R.drawable.flow_ic_stop : R.drawable.flow_ic_speaker);
        speaker.setColorFilter(speaking ? KeyboardStyle.accentColor(getContext()) : mDimColor);
        speaker.setImageAlpha(none ? 90 : 255);
        ScreenReader.nameActions(speaker, speaking ? R.string.flow_translator_do_stop
                : none ? R.string.flow_translator_do_voice : R.string.flow_translator_do_read, 0);
        speaker.setContentDescription(speaking ? getContext().getString(R.string.flow_translator_speak_stop)
                : getContext().getString(none ? R.string.flow_translator_no_voice_name
                        : R.string.flow_translator_speak, language));
    }

    /** The translation that Insert would insert, or "" while there is none for the text as it is. */
    public String translation() {
        return mTranslation;
    }

    /** The text or the cursor changed. */
    public void refresh() {
        mBox.refresh();
        showClose();
    }

    /** Red once the X has cleared the text; what it does next is also its name. */
    private void showClose() {
        final String text = mBox.mShown == null ? "" : mBox.mShown.text();
        mClose.onText(text);
        for (final ImageButton view : new ImageButton[] { mCloseBelow, mCloseBeside }) {
            view.setColorFilter(mClose.isRed() ? KeyboardStyle.warningColor(getContext()) : mDimColor);
            view.setContentDescription(getContext().getString(text.isEmpty()
                    ? R.string.flow_translator_close : R.string.flow_translator_clear));
        }
    }

    public void showNothing() {
        textChanged();
        show(getContext().getString(R.string.flow_translator_result), mDimColor, "");
    }

    /** The translation shown is of an older text; the first one may take a while. */
    public void showWaiting() {
        textChanged();
        final CharSequence old = mTranslation.isEmpty() && mResult.getTag() == null
                ? getContext().getString(R.string.flow_translator_waiting) : mResult.getText();
        final Object translated = mResult.getTag();
        show(old, mDimColor, "");
        mResult.setTag(translated);
    }

    public void showTranslation(final String text, final Translation outcome) {
        final boolean check = outcome == Translation.CHECK;
        if (check || outcome == Translation.TRANSLATED) {
            show(spokenIn(text, mTo), mTextColor, text);
            mResult.setTag(outcome); // stays, dimmed, until the next one
            mNote.setVisibility(check ? VISIBLE : GONE);
            final SpannableStringBuilder words = new SpannableStringBuilder(mTo.getText()).append(": ")
                    .append(spokenIn(text, mTo));
            sayAfterTyping(check ? words.append(". ").append(mNote.getText()) : words);
            return;
        }
        final String problem = getContext().getString(switch (outcome) {
            case TOO_LONG -> R.string.flow_translator_too_long;
            case NO_MODEL -> R.string.flow_translator_no_model;
            default -> R.string.flow_translator_failed;
        });
        show(problem, mDimColor, "");
        sayAfterTyping(problem);
    }

    /** [text], marked with its language, so a screen reader can pick the right voice. */
    private static CharSequence spokenIn(final String text, final TextView menu) {
        final SpannableString marked = new SpannableString(text);
        if (menu.getTag() instanceof String language) {
            marked.setSpan(new LocaleSpan(Locale.forLanguageTag(language)), 0, text.length(),
                    Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        }
        return marked;
    }

    /** What was waiting to be said is about an older text. */
    private void textChanged() {
        mChangedAt = SystemClock.uptimeMillis();
        removeCallbacks(mSay);
    }

    /** The translation comes away from the finger, so it is read out, but not in the middle of typing. */
    private void sayAfterTyping(final CharSequence words) {
        removeCallbacks(mSay);
        if (!ScreenReader.isOn()) return;
        mToSay = words;
        postDelayed(mSay, sayIn(mChangedAt, SystemClock.uptimeMillis()));
    }

    static long sayIn(final long changedAt, final long now) {
        return Math.max(0, changedAt + SAY_AFTER_MS - now);
    }

    /** Which field is typed in now, which only the cursor shows. */
    public void sayTyping(final boolean here) {
        say(here ? R.string.flow_translator_said_typing : R.string.flow_translator_said_typing_app);
    }

    public void sayLanguages() {
        ScreenReader.say(this, getContext().getString(R.string.flow_translator_said_languages,
                mFrom.getText(), mTo.getText()));
    }

    public void say(final int words) {
        ScreenReader.say(this, getContext().getString(words));
    }

    private void show(final CharSequence shown, final int color, final String insertable) {
        mTranslation = insertable;
        mResult.setTag(null);
        if (!TextUtils.equals(shown, mResult.getText())) {
            mResult.setText(shown);
            mResult.scrollTo(0, 0);
        }
        mResult.setTextColor(color);
        mNote.setVisibility(GONE);
        // Its place stays, so the text beside it doesn't wrap anew with every pause.
        mInsert.setVisibility(insertable.isEmpty() ? INVISIBLE : VISIBLE);
    }

    private void dismissMenu() {
        if (mMenu != null) mMenu.dismiss();
        mMenu = null;
    }

    private void openMenu(final TextView anchor, final boolean left) {
        dismissMenu();
        final Context context = getContext();
        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (final String language : TranslatorLanguages.all()) {
            final boolean chosen = language.equals(anchor.getTag());
            final TextView item = new TextView(context);
            style(item, 16);
            item.setText(TranslatorLanguages.name(language));
            item.setTextColor(chosen ? KeyboardStyle.accentColor(context) : mTextColor);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(16), 0, dp(16), 0);
            item.setBackgroundResource(R.drawable.flow_flat_key);
            item.setSelected(chosen);
            item.setOnClickListener(v -> {
                dismissMenu();
                mListener.onPickLanguage(left, language);
            });
            list.addView(item, new LayoutParams(LayoutParams.MATCH_PARENT, dp(44)));
        }
        final ScrollView scroller = new ScrollView(context);
        scroller.addView(list);
        final GradientDrawable panel = new GradientDrawable();
        panel.setCornerRadius(dp(12));
        panel.setColor(KeyboardStyle.backdrop(context));
        panel.setStroke(dp(1), KeyboardStyle.panelBorder(context));
        scroller.setBackground(panel);
        final int title = left ? R.string.flow_translator_from_menu : R.string.flow_translator_to_menu;
        ScreenReader.namePane(scroller, title);

        final int[] at = new int[2];
        anchor.getLocationInWindow(at);
        final int top = at[1] + anchor.getHeight();
        final int wanted = TranslatorLanguages.all().size() * dp(44) + dp(8);
        final int height = Math.min(wanted, anchor.getRootView().getHeight() - top - dp(8));
        scroller.setVerticalScrollBarEnabled(height < wanted);
        mMenu = new PopupWindow(scroller, Math.min(anchor.getWidth(), dp(280)), height);
        mMenu.setOutsideTouchable(true);
        mMenu.setElevation(dp(8));
        mMenu.showAtLocation(anchor, Gravity.TOP | Gravity.LEFT,
                left ? at[0] : at[0] + anchor.getWidth() - mMenu.getWidth(), top);
        say(title); // the title of a popup's pane is not said by itself
    }

    @Override
    protected void onDetachedFromWindow() {
        dismissMenu();
        super.onDetachedFromWindow();
    }

    /** A language menu. */
    private TextView menu(final boolean left) {
        final TextView view = new TextView(getContext());
        style(view, 15);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL | (left ? Gravity.LEFT : Gravity.RIGHT));
        view.setBackground(pill((mDimColor & 0x00FFFFFF) | 0x80000000, dp(2)));
        view.setPadding(dp(left ? 16 : 10), 0, dp(left ? 10 : 16), 0);
        final Drawable arrow = getContext().getDrawable(R.drawable.flow_ic_menu_arrow).mutate();
        arrow.setTint(mDimColor);
        arrow.setBounds(0, 0, dp(20), dp(20));
        view.setCompoundDrawables(left ? null : arrow, null, left ? arrow : null, null);
        view.setOnClickListener(v -> openMenu(view, left));
        ScreenReader.actAs(view, android.widget.Spinner.class);
        return view;
    }

    private ImageButton speaker(final boolean left) {
        final ImageButton view = icon(R.drawable.flow_ic_speaker, R.string.flow_translator_speak);
        view.setOnClickListener(v -> mListener.onSpeak(left,
                !left ? mTranslation : mBox.mShown == null ? "" : mBox.mShown.text()));
        return view;
    }

    /** Round ends and an outline, [inset] smaller than the view above and below. */
    private Drawable pill(final int outline, final int inset) {
        final StateListDrawable states = new StateListDrawable();
        for (final boolean pressed : new boolean[] { true, false }) {
            final GradientDrawable shape = new GradientDrawable();
            shape.setCornerRadius(dp(100));
            shape.setStroke(dp(1), outline);
            shape.setColor(pressed ? PRESSED : Color.TRANSPARENT);
            states.addState(pressed ? new int[] { android.R.attr.state_pressed } : new int[0], shape);
        }
        return new InsetDrawable(states, 0, inset, 0, inset);
    }

    private LinearLayout cell(final View speaker, final View text) {
        final LinearLayout cell = new LinearLayout(getContext());
        cell.setGravity(Gravity.CENTER_VERTICAL);
        cell.addView(speaker, new LayoutParams(dp(48), dp(38)));
        cell.addView(text, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        return cell;
    }

    private ImageButton closeButton() {
        final ImageButton view = icon(R.drawable.flow_ic_clear, R.string.flow_translator_close);
        view.setOnClickListener(v -> {
            if (TranslatorClose.closes(mBox.mShown == null ? "" : mBox.mShown.text())) {
                mListener.onCloseTranslator();
                return;
            }
            mListener.onClearTranslator();
            mClose.onCleared();
            showClose();
        });
        return view;
    }

    private ImageButton icon(final int icon, final int description) {
        final ImageButton view = new ImageButton(getContext());
        view.setImageResource(icon);
        view.setColorFilter(mDimColor);
        view.setBackgroundResource(R.drawable.flow_flat_key);
        view.setContentDescription(getContext().getString(description));
        return view;
    }

    private void style(final TextView view, final int sp) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(mTextColor);
        view.setTypeface(KeyboardStyle.typeface(getContext()));
    }

    private int dp(final int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Where two texts start to differ, and how many characters there went and came. */
    static int[] changed(final String before, final String after) {
        final int shorter = Math.min(before.length(), after.length());
        int start = 0;
        while (start < shorter && before.charAt(start) == after.charAt(start)) start++;
        int end = 0;
        while (end < shorter - start && before.charAt(before.length() - 1 - end)
                == after.charAt(after.length() - 1 - end)) end++;
        return new int[] { start, before.length() - start - end, after.length() - start - end };
    }

    /** Draws the box's text and cursor. It is never focused, so Android's own text field wouldn't draw one. */
    private static final class BoxView extends TextView {
        private static final long BLINK_MS = 500;
        private final Paint mCursor = new Paint();
        private final int mAccent;
        private final int mText;
        private final int mDim;
        private final Runnable mOnTouch;
        private final Runnable mBlink = this::blink;
        private boolean mTyping;
        private boolean mCursorOn;
        private String mSaid = "";
        TranslatorBox mShown;

        BoxView(final Context context, final int accent, final int text, final int dim,
                final Runnable onTouch) {
            super(context);
            mOnTouch = onTouch;
            mAccent = accent;
            mText = text;
            mDim = dim;
            mCursor.setColor(accent);
            mCursor.setStrokeWidth(2 * getResources().getDisplayMetrics().density);
            setOnClickListener(v -> mOnTouch.run()); // a screen reader's double tap
            ScreenReader.nameActions(this, R.string.flow_translator_do_type, 0);
        }

        void setTyping(final boolean typing) {
            mTyping = typing;
            showCursor();
        }

        /** Solid right after typing, then blinking, as in Android's own fields. */
        private void showCursor() {
            removeCallbacks(mBlink);
            mCursorOn = mTyping;
            invalidate();
            if (mTyping && isAttachedToWindow()) postDelayed(mBlink, BLINK_MS);
        }

        private void blink() {
            if (!mTyping) return;
            mCursorOn = !mCursorOn;
            invalidate();
            postDelayed(mBlink, BLINK_MS);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            showCursor();
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(mBlink);
            super.onDetachedFromWindow();
        }

        /** To a screen reader this is a field like any other. */
        @Override
        public void onInitializeAccessibilityNodeInfo(final AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            final String text = mShown == null ? "" : mShown.text();
            info.setClassName(EditText.class.getName());
            info.setEditable(true);
            info.setMultiLine(true);
            info.setHintText(getContext().getString(R.string.flow_translator_type));
            info.setShowingHintText(text.isEmpty());
            if (!text.isEmpty()) info.setTextSelection(mShown.selectionStart(), mShown.selectionEnd());
        }

        /** Tells a screen reader what was typed or deleted, which it repeats as its user has set it. */
        private void reportChange(final String text) {
            final String before = mSaid;
            mSaid = text;
            if (before.equals(text) || !ScreenReader.isOn() || !isShown()) return;
            final int[] change = changed(before, text);
            final AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED);
            event.setSource(this);
            event.setClassName(EditText.class.getName());
            event.setPackageName(getContext().getPackageName());
            event.setEnabled(true);
            event.setBeforeText(before);
            event.getText().add(text);
            event.setFromIndex(change[0]);
            event.setRemovedCount(change[1]);
            event.setAddedCount(change[2]);
            if (getParent() != null) getParent().requestSendAccessibilityEvent(this, event);
        }

        void refresh() {
            if (mShown == null) return;
            reportChange(mShown.text());
            showCursor();
            final boolean empty = mShown.text().isEmpty();
            setTextColor(empty ? mDim : mText);
            if (empty) {
                setText(R.string.flow_translator_type);
                scrollTo(0, 0);
                return;
            }
            final SpannableString text = new SpannableString(mShown.text());
            if (mShown.composingStart() >= 0) {
                text.setSpan(new UnderlineSpan(), mShown.composingStart(), mShown.composingEnd(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            final int from = Math.min(mShown.selectionStart(), mShown.selectionEnd());
            final int to = Math.max(mShown.selectionStart(), mShown.selectionEnd());
            if (from < to) {
                text.setSpan(new BackgroundColorSpan((mAccent & 0x00FFFFFF) | 0x55000000), from, to,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            setText(text);
            post(this::showCursorLine);
        }

        private void showCursorLine() {
            final Layout layout = getLayout();
            if (layout == null || mShown == null) return;
            final int line = layout.getLineForOffset(Math.min(mShown.selectionEnd(), getText().length()));
            final int room = getHeight() - getTotalPaddingTop() - getTotalPaddingBottom();
            final int top = getScrollY();
            if (layout.getLineBottom(line) > top + room) {
                scrollTo(0, layout.getLineBottom(line) - room);
            } else if (layout.getLineTop(line) < top) {
                scrollTo(0, layout.getLineTop(line));
            }
        }

        int offsetInNextLine(final int offset, final boolean up) {
            final Layout layout = getLayout();
            final int length = mShown == null ? 0 : mShown.text().length();
            if (layout == null || length == 0) return up ? 0 : length;
            final int line = layout.getLineForOffset(Math.min(offset, length)) + (up ? -1 : 1);
            if (line < 0) return 0;
            if (line >= layout.getLineCount()) return length;
            return layout.getOffsetForHorizontal(line, layout.getPrimaryHorizontal(Math.min(offset, length)));
        }

        @Override
        protected void onDraw(final Canvas canvas) {
            super.onDraw(canvas);
            final Layout layout = getLayout();
            if (!mCursorOn || layout == null || mShown == null || mShown.selectionStart() != mShown.selectionEnd()) return;
            final int offset = Math.min(mShown.selectionEnd(), getText().length());
            final int line = layout.getLineForOffset(offset);
            final float x = getTotalPaddingLeft() + layout.getPrimaryHorizontal(offset);
            final int top = getTotalPaddingTop();
            canvas.drawLine(x, top + layout.getLineTop(line), x, top + layout.getLineBottom(line), mCursor);
        }

        @Override
        public boolean onTouchEvent(final MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_UP && mShown != null) {
                performClick();
                if (mShown == null || mShown.text().isEmpty()) return true;
                final int offset = getOffsetForPosition(event.getX(), event.getY());
                if (offset >= 0) mShown.setSelection(offset, offset);
            }
            return true;
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }
    }
}
