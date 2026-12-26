/*
 * Copyright (C) 2011 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.inputmethod.latin.suggestions;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import androidx.core.view.ViewCompat;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.View.OnLongClickListener;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.ImageButton;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.android.inputmethod.accessibility.AccessibilityUtils;
import com.android.inputmethod.keyboard.Keyboard;
import com.android.inputmethod.keyboard.MainKeyboardView;
import com.android.inputmethod.keyboard.MoreKeysPanel;
import com.android.inputmethod.latin.AudioAndHapticFeedbackManager;
import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.SuggestedWords;
import com.android.inputmethod.latin.SuggestedWords.SuggestedWordInfo;
import com.android.inputmethod.latin.common.Constants;
import com.android.inputmethod.latin.define.DebugFlags;
import com.android.inputmethod.latin.settings.Settings;
import com.android.inputmethod.latin.settings.SettingsValues;
import com.android.inputmethod.latin.suggestions.MoreSuggestionsView.MoreSuggestionsListener;
import com.android.inputmethod.latin.utils.ImportantNoticeUtils;

import java.util.ArrayList;

public final class SuggestionStripView extends RelativeLayout implements OnClickListener,
        OnLongClickListener {
    public interface Listener {
        public void showImportantNoticeContents();
        public void pickSuggestionManually(SuggestedWordInfo word);
        public void onCodeInput(int primaryCode, int x, int y, boolean isKeyRepeat);
        // FlowType: adds the emoji suggested for the word just typed.
        public void pickSuggestedEmoji(String emoji);
        // FlowType: the mic key (dev.flowtype.ime.VoiceBar).
        public void onVoicePress();
        public void onVoiceHold();
        public void onVoiceLetGo();
        public void onVoiceAgain();
        // FlowType: works the last dictation into the one before it.
        public void applyDictationEdit();
        // FlowType: puts back what was said before a dictation's cleanup.
        public void undoDictationCleanup();
        // FlowType: opens the keyboard size and position editor.
        public default void startPlacementEditor() {}
        // FlowType: clipboard history: whether its key shows, and a tap on it.
        public default boolean offersClipboard() { return false; }
        public default void openClipboard() {}
        // FlowType: the translator: whether its key shows, whether it is open, and a tap on the key.
        public default boolean offersTranslator() { return false; }
        public default boolean isTranslatorOpen() { return false; }
        public default void toggleTranslator() {}
        // FlowType: a tap on the paste button.
        public default void pasteOffered() {}
        // Futhok: turns autocorrect on or off in this kind of field of this app.
        public default void toggleFieldCorrection() {}
        // FlowType: a key of the keyboard that the user put in the bar went down, types (its
        // text if it has one, else its code), and came up.
        public default void onBarKeyDown(int code, int repeat) {}
        public default void onBarKeyType(int code, String text, boolean isRepeat) {}
        public default void onBarKeyUp(int code) {}
    }

    static final boolean DBG = DebugFlags.DEBUG_ENABLED;
    private static final float DEBUG_INFO_TEXT_SIZE_IN_DIP = 6.0f;

    private final ViewGroup mSuggestionsStrip;
    private final ImageButton mVoiceKey;
    private final ImageButton mPlacementKey; // FlowType: opens the placement editor
    private final ImageButton mClipboardKey; // FlowType: opens clipboard history
    private final ImageButton mTranslatorKey; // FlowType: opens and closes the translator
    // FlowType: the cursor close-up, over the strip while the cursor moves from the spacebar.
    private final dev.flowtype.ime.CursorCloseUpView mCursorCloseUp;
    private final View mImportantNoticeStrip;
    MainKeyboardView mMainKeyboardView;

    private final View mMoreSuggestionsContainer;
    private final MoreSuggestionsView mMoreSuggestionsView;
    private final MoreSuggestions.Builder mMoreSuggestionsBuilder;

    private final ArrayList<TextView> mWordViews = new ArrayList<>();
    private final ArrayList<TextView> mDebugInfoViews = new ArrayList<>();
    private final ArrayList<View> mDividerViews = new ArrayList<>();

    Listener mListener;
    private SuggestedWords mSuggestedWords = SuggestedWords.getEmptyInstance();
    private int mStartIndexOfMoreSuggestions;

    private final SuggestionStripLayoutHelper mLayoutHelper;
    private final StripVisibilityGroup mStripVisibilityGroup;

    private static class StripVisibilityGroup {
        private final View mSuggestionStripView;
        private final View mSuggestionsStrip;
        private final View mImportantNoticeStrip;

        public StripVisibilityGroup(final View suggestionStripView,
                final ViewGroup suggestionsStrip, final View importantNoticeStrip) {
            mSuggestionStripView = suggestionStripView;
            mSuggestionsStrip = suggestionsStrip;
            mImportantNoticeStrip = importantNoticeStrip;
            showSuggestionsStrip();
        }

        public void setLayoutDirection(final boolean isRtlLanguage) {
            final int layoutDirection = isRtlLanguage ? ViewCompat.LAYOUT_DIRECTION_RTL
                    : ViewCompat.LAYOUT_DIRECTION_LTR;
            ViewCompat.setLayoutDirection(mSuggestionStripView, layoutDirection);
            ViewCompat.setLayoutDirection(mSuggestionsStrip, layoutDirection);
            ViewCompat.setLayoutDirection(mImportantNoticeStrip, layoutDirection);
        }

        public void showSuggestionsStrip() {
            mSuggestionsStrip.setVisibility(VISIBLE);
            mImportantNoticeStrip.setVisibility(INVISIBLE);
        }

        public void showImportantNoticeStrip() {
            mSuggestionsStrip.setVisibility(INVISIBLE);
            mImportantNoticeStrip.setVisibility(VISIBLE);
        }

        public boolean isShowingImportantNoticeStrip() {
            return mImportantNoticeStrip.getVisibility() == VISIBLE;
        }
    }

    /**
     * Construct a {@link SuggestionStripView} for showing suggestions to be picked by the user.
     * @param context
     * @param attrs
     */
    public SuggestionStripView(final Context context, final AttributeSet attrs) {
        this(context, attrs, R.attr.suggestionStripViewStyle);
    }

    public SuggestionStripView(final Context context, final AttributeSet attrs,
            final int defStyle) {
        super(context, attrs, defStyle);

        final LayoutInflater inflater = LayoutInflater.from(context);
        inflater.inflate(R.layout.suggestions_strip, this);

        mSuggestionsStrip = (ViewGroup)findViewById(R.id.suggestions_strip);
        mVoiceKey = (ImageButton)findViewById(R.id.suggestions_strip_voice_key);
        mPlacementKey = (ImageButton)findViewById(R.id.suggestions_strip_placement_key);
        mPlacementKey.setOnClickListener(this);
        mClipboardKey = (ImageButton)findViewById(R.id.suggestions_strip_clipboard_key);
        mClipboardKey.setOnClickListener(this);
        mTranslatorKey = (ImageButton)findViewById(R.id.suggestions_strip_translator_key);
        mTranslatorKey.setOnClickListener(this);
        mImportantNoticeStrip = findViewById(R.id.important_notice_strip);
        mStripVisibilityGroup = new StripVisibilityGroup(this, mSuggestionsStrip,
                mImportantNoticeStrip);

        for (int pos = 0; pos < SuggestedWords.MAX_SUGGESTIONS; pos++) {
            final TextView word = new TextView(context, null, R.attr.suggestionWordStyle);
            word.setContentDescription(getResources().getString(R.string.spoken_empty_suggestion));
            word.setOnClickListener(this);
            word.setOnLongClickListener(this);
            mWordViews.add(word);
            final View divider = inflater.inflate(R.layout.suggestion_divider, null);
            mDividerViews.add(divider);
            final TextView info = new TextView(context, null, R.attr.suggestionWordStyle);
            info.setTextColor(Color.WHITE);
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, DEBUG_INFO_TEXT_SIZE_IN_DIP);
            mDebugInfoViews.add(info);
        }

        mLayoutHelper = new SuggestionStripLayoutHelper(
                context, attrs, defStyle, mWordViews, mDividerViews, mDebugInfoViews);

        mMoreSuggestionsContainer = inflater.inflate(R.layout.more_suggestions, null);
        mMoreSuggestionsView = (MoreSuggestionsView)mMoreSuggestionsContainer
                .findViewById(R.id.more_suggestions_view);
        mMoreSuggestionsBuilder = new MoreSuggestions.Builder(context, mMoreSuggestionsView);

        final Resources res = context.getResources();
        mMoreSuggestionsModalTolerance = res.getDimensionPixelOffset(
                R.dimen.config_more_suggestions_modal_tolerance);
        mMoreSuggestionsSlidingDetector = new GestureDetector(
                context, mMoreSuggestionsSlidingListener);

        final TypedArray keyboardAttr = context.obtainStyledAttributes(attrs,
                R.styleable.Keyboard, defStyle, R.style.SuggestionStripView);
        final Drawable iconVoice = keyboardAttr.getDrawable(R.styleable.Keyboard_iconShortcutKey);
        keyboardAttr.recycle();
        mVoiceKey.setImageDrawable(iconVoice);
        if (dev.flowtype.ime.KeyboardStyle.tintsIcons(context)) {
            // FlowType: like the bar's other keys, in the theme's colour.
            mVoiceKey.setImageTintList(android.content.res.ColorStateList.valueOf(
                    dev.flowtype.ime.KeyboardStyle.color(context.getTheme(),
                            R.attr.flowStripIcon, Color.GRAY)));
        }
        mVoiceIdleBackground = mVoiceKey.getBackground();

        // FlowType: the cursor close-up takes the strip's colours, and the theme's accent.
        mCursorCloseUp = new dev.flowtype.ime.CursorCloseUpView(context);
        final TypedArray stripAttr = context.obtainStyledAttributes(attrs,
                R.styleable.SuggestionStripView, defStyle, R.style.SuggestionStripView);
        final int textColor = stripAttr.getColor(
                R.styleable.SuggestionStripView_colorAutoCorrect, Color.WHITE);
        final int dimColor = stripAttr.getColor(
                R.styleable.SuggestionStripView_colorSuggested, Color.GRAY);
        stripAttr.recycle();
        mCursorCloseUp.setColors(textColor, dimColor,
                dev.flowtype.ime.KeyboardStyle.accentColor(context));
        mCursorCloseUp.setVisibility(GONE);

        // FlowType: the undo chip, between the strip's two keys.
        final float dp = getResources().getDisplayMetrics().density;
        mUndoChip = new TextView(context);
        final android.graphics.drawable.GradientDrawable chip =
                new android.graphics.drawable.GradientDrawable();
        chip.setCornerRadius(8 * dp);
        chip.setStroke(Math.round(dp), dimColor);
        mUndoChip.setBackground(chip);
        mUndoChip.setTextColor(textColor);
        mUndoChip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        mUndoChip.setSingleLine(true);
        mUndoChip.setEllipsize(TextUtils.TruncateAt.END);
        mUndoChip.setGravity(android.view.Gravity.CENTER_VERTICAL);
        mUndoChip.setPadding(Math.round(10 * dp), 0, Math.round(12 * dp), 0);
        final android.graphics.drawable.Drawable icon =
                context.getDrawable(R.drawable.flow_ic_undo).mutate();
        icon.setTint(dev.flowtype.ime.KeyboardStyle.accentColor(context));
        icon.setBounds(0, 0, Math.round(20 * dp), Math.round(20 * dp));
        mUndoChip.setCompoundDrawablesRelative(icon, null, null, null);
        mUndoChip.setCompoundDrawablePadding(Math.round(8 * dp));
        mUndoChip.setOnClickListener(this);
        mUndoChip.setVisibility(GONE);
        final LayoutParams between = new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.MATCH_PARENT);
        between.addRule(ALIGN_PARENT_LEFT);
        between.addRule(LEFT_OF, R.id.suggestions_strip_edit_chip);
        between.setMargins(Math.round(4 * dp), Math.round(5 * dp), Math.round(4 * dp),
                Math.round(5 * dp));
        // FlowType: voice mode, over the suggestions; the chip and the mic key stay on top of it.
        mVoiceBar = new dev.flowtype.ime.VoiceBar(context, dimColor);
        addView(mVoiceBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setUpVoiceKey();
        addView(mUndoChip, between);
        // FlowType: beside it, for a dictation that may correct the one before it.
        mEditChip = new TextView(context);
        mEditChip.setId(R.id.suggestions_strip_edit_chip);
        final android.graphics.drawable.GradientDrawable edit =
                new android.graphics.drawable.GradientDrawable();
        edit.setCornerRadius(8 * dp);
        mEditChip.setBackground(edit);
        mEditChip.setText(R.string.flow_edit_apply);
        mEditChip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        mEditChip.setSingleLine(true);
        mEditChip.setGravity(android.view.Gravity.CENTER);
        mEditChip.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), 0);
        mEditChip.setOnClickListener(v -> {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    Constants.CODE_UNSPECIFIED, this);
            mListener.applyDictationEdit();
        });
        mEditChip.setVisibility(GONE);
        final LayoutParams right = new LayoutParams(LayoutParams.WRAP_CONTENT,
                LayoutParams.MATCH_PARENT);
        right.addRule(ALIGN_PARENT_RIGHT);
        right.setMargins(0, Math.round(5 * dp), Math.round(4 * dp), Math.round(5 * dp));
        addView(mEditChip, right);
        mUndoColor = textColor;
        mOnAccent = dev.flowtype.ime.KeyboardStyle.onAccentColor(context);
        mUndoIconColor = dev.flowtype.ime.KeyboardStyle.accentColor(context);
        mUndoOutline = dimColor;
        mVoiceKey.bringToFront();

        addView(mCursorCloseUp, new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.MATCH_PARENT));
    }

    private final TextView mUndoChip;
    private final TextView mEditChip;
    private int mOnAccent; // FlowType: text and icons on the accent
    private final int mUndoColor;
    private final int mUndoIconColor;
    private final int mUndoOutline;
    private final dev.flowtype.ime.VoiceBar mVoiceBar;

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void setUpVoiceKey() {
        mVoiceBar.setListener(new dev.flowtype.ime.VoiceBar.Listener() {
            @Override
            public void onVoicePress() {
                mListener.onVoicePress();
            }

            @Override
            public void onVoiceHold() {
                mListener.onVoiceHold();
            }

            @Override
            public void onVoiceLetGo() {
                mListener.onVoiceLetGo();
            }

            @Override
            public void onVoiceAgain() {
                mListener.onVoiceAgain();
            }

            @Override
            public void onVoiceTap() {
                mListener.onCodeInput(Constants.CODE_SHORTCUT,
                        Constants.SUGGESTION_STRIP_COORDINATE,
                        Constants.SUGGESTION_STRIP_COORDINATE, false /* isKeyRepeat */);
            }

            @Override
            public void onVoiceFilled(final float filled) {
                lowerContents(filled);
            }

            @Override
            public void onKeyCovered(final boolean covered) {
                if (covered) {
                    mVoiceKey.setImageTintList(
                            android.content.res.ColorStateList.valueOf(mOnAccent));
                } else {
                    styleVoiceKey();
                }
            }

            @Override
            public void onVoiceClick(final boolean down) {
                final AudioAndHapticFeedbackManager feedback =
                        AudioAndHapticFeedbackManager.getInstance();
                if (down) {
                    feedback.performHapticAndAudioFeedback(Constants.CODE_UNSPECIFIED, mVoiceKey);
                } else {
                    feedback.performReleaseHapticFeedback();
                }
            }
        });
        mVoiceKey.setOnTouchListener((v, e) -> {
            final boolean handled = mVoiceBar.onKeyTouch(e);
            afterMicTouch();
            return handled;
        });
        // Only screen readers get here, as the touch listener takes every touch: a double tap
        // enters voice mode at once, and a double tap and hold leaves it.
        mVoiceKey.setOnClickListener(v -> {
            if (mVoiceBar.isOpen()) {
                mListener.onCodeInput(Constants.CODE_SHORTCUT,
                        Constants.SUGGESTION_STRIP_COORDINATE,
                        Constants.SUGGESTION_STRIP_COORDINATE, false /* isKeyRepeat */);
            } else {
                mListener.onVoiceHold();
            }
        });
        mVoiceKey.setOnLongClickListener(v -> {
            mListener.onVoiceHold();
            return true;
        });
        dev.flowtype.ime.ScreenReader.nameActions(mVoiceKey, R.string.flow_do_voice_start,
                R.string.flow_do_voice_start);
    }

    /** The hint is written where the suggestions are. */
    private void afterMicTouch() {
        if (mVoiceBar.isOpen()) return;
        mSuggestionsStrip.setAlpha(mVoiceBar.isShowingHint() || isOffering() ? 0f : 1f);
        if (mVoiceBar.isShowingHint()) {
            postDelayed(this::showSuggestionsAgain, dev.flowtype.ime.VoiceBar.HINT_MS);
        }
    }

    // FlowType: a mic key among the keys of the keyboard does what the one up here does, so its
    // touches come here (MainKeyboardView.FlowMicKey).
    public void micKeyDown(final float x, final float y) {
        mVoiceBar.keyDown(x, y);
        afterMicTouch();
    }

    public void micKeyMove(final float x, final float y) {
        mVoiceBar.keyMove(x, y);
        afterMicTouch();
    }

    public void micKeyUp(final boolean up) {
        mVoiceBar.keyUp(up);
        afterMicTouch();
    }

    private void showSuggestionsAgain() {
        if (!mVoiceBar.isShowingHint() && !isOffering()) {
            mSuggestionsStrip.setAlpha(1f);
        }
    }

    // FlowType: with no line under the strip, its contents belong in the middle between the line on
    // top and the keys, which start a little below the strip.
    private float mLowerBy;

    /** [gap] is the empty space between the strip and the first row of keys. */
    public void setGapBelow(final int gap) {
        final float line = getResources().getDisplayMetrics().density;
        mLowerBy = (gap + line) / 2;
        mVoiceBar.setLowered(mLowerBy);
        lowerContents(mVoiceBar.isOpen() ? 1 : 0);
    }

    /** Voice mode's bar is as high as the strip, so what is on it goes back to the strip's middle. */
    private void lowerContents(final float filled) {
        final float y = mLowerBy * (1 - filled);
        for (final View view : new View[] { mSuggestionsStrip, mImportantNoticeStrip, mPlacementKey,
                mClipboardKey, mTranslatorKey, mVoiceKey, mUndoChip, mEditChip, mCursorCloseUp }) {
            view.setTranslationY(y);
        }
        for (final View view : mBarKeys.values()) view.setTranslationY(y);
    }

    /** FlowType: voice mode was entered or left. */
    public void setVoiceMode(final boolean on) {
        dismissMoreSuggestionsPanel();
        mVoiceBar.setOpen(on);
        mPlacementKey.setEnabled(!on);
        mClipboardKey.setEnabled(!on);
        mTranslatorKey.setEnabled(!on);
        dev.flowtype.ime.ScreenReader.cover(mPlacementKey, on);
        dev.flowtype.ime.ScreenReader.cover(mClipboardKey, on);
        dev.flowtype.ime.ScreenReader.cover(mTranslatorKey, on);
        for (final View view : mBarKeys.values()) {
            view.setEnabled(!on);
            dev.flowtype.ime.ScreenReader.cover(view, on);
        }
        placeBar(); // the mic is on the bar in voice mode, wherever the user has it otherwise
        styleUndoChip();
        setVoiceState(mVoiceState, 0f);
    }

    /** On the accent of voice mode the chip takes the colour of text on it. */
    private void styleUndoChip() {
        final boolean on = mVoiceBar.isOpen();
        mUndoChip.setTextColor(on ? mOnAccent : mUndoColor);
        ((android.graphics.drawable.GradientDrawable) mUndoChip.getBackground()).setStroke(
                Math.round(getResources().getDisplayMetrics().density),
                on ? (mOnAccent & 0x00FFFFFF) | 0xB3000000 : mUndoOutline);
        mUndoChip.getCompoundDrawablesRelative()[0].setTint(on ? mOnAccent : mUndoIconColor);
        // Filled, as it is the one to notice: the accent, or white on voice mode's accent.
        ((android.graphics.drawable.GradientDrawable) mEditChip.getBackground()).setColor(
                on ? mOnAccent : mUndoIconColor);
        mEditChip.setTextColor(on ? mUndoIconColor : mOnAccent);
        mVoiceBar.setCovered(isOffering());
        // The bar or a chip is drawn over the suggestions.
        dev.flowtype.ime.ScreenReader.cover(mSuggestionsStrip, on || isOffering());
    }

    /** Whether a chip is where the suggestions would be. */
    private boolean isOffering() {
        return mUndoChip.getVisibility() == VISIBLE || mEditChip.getVisibility() == VISIBLE;
    }

    /** FlowType: offers to work the last dictation into the one before it, or no longer does. */
    public void offerEdit(final boolean offer) {
        if (offer) dismissMoreSuggestionsPanel();
        mEditChip.setTypeface(dev.flowtype.ime.KeyboardStyle.typeface(getContext()));
        mEditChip.setVisibility(offer ? VISIBLE : GONE);
        placeChips();
        styleUndoChip();
        mSuggestionsStrip.setAlpha(isOffering() ? 0f : 1f);
    }

    private dev.flowtype.ime.Dictation.State mVoiceState = dev.flowtype.ime.Dictation.State.IDLE;

    /**
     * FlowType: right after a dictation's cleanup, shows what was said in place of the
     * suggestions; a tap puts it back. {@code null} brings the suggestions back.
     */
    public void offerUndo(final String raw) {
        final boolean show = raw != null;
        if (show) {
            dismissMoreSuggestionsPanel();
            mUndoChip.setTypeface(dev.flowtype.ime.KeyboardStyle.typeface(getContext()));
            mUndoChip.setText(raw);
            mUndoChip.setContentDescription(
                    getContext().getString(R.string.flow_dictation_undo, raw));
        } else {
            // What was said is not kept anywhere once it can no longer be put back.
            mUndoChip.setText("");
            mUndoChip.setContentDescription(null);
        }
        mUndoChip.setVisibility(show ? VISIBLE : GONE);
        styleUndoChip();
        mSuggestionsStrip.setAlpha(isOffering() ? 0f : 1f);
    }

    /**
     * FlowType: shows the text around the cursor in place of the suggestions, magnified;
     * {@code null} hides it and brings the suggestions back.
     */
    public void showCursorCloseUp(final dev.flowtype.ime.CursorCloseUp closeUp,
            final int movedChars, final int movedLines) {
        final boolean show = closeUp != null;
        final float alpha = show ? 0f : 1f;
        mSuggestionsStrip.setAlpha(alpha);
        mImportantNoticeStrip.setAlpha(alpha);
        mPlacementKey.setAlpha(alpha);
        mClipboardKey.setAlpha(alpha);
        mTranslatorKey.setAlpha(alpha);
        for (final View view : mBarKeys.values()) view.setAlpha(alpha);
        mUndoChip.setAlpha(alpha);
        mEditChip.setAlpha(alpha);
        mVoiceBar.setAlpha(alpha);
        mVoiceKey.setAlpha(alpha);
        if (show) {
            dismissMoreSuggestionsPanel();
            mCursorCloseUp.setVisibility(VISIBLE);
            mCursorCloseUp.show(closeUp, movedChars, movedLines);
        } else {
            mCursorCloseUp.clear();
            mCursorCloseUp.setVisibility(GONE);
        }
    }

    /**
     * A connection back to the input method.
     * @param listener
     */
    public void setListener(final Listener listener, final View inputView) {
        mListener = listener;
        mMainKeyboardView = (MainKeyboardView)inputView.findViewById(R.id.keyboard_view);
    }

    /**
     * FlowType: the mic key's look. In voice mode the bar behind it shows what is going on
     * ({@link dev.flowtype.ime.VoiceBar}). Outside it, a faint accent circle while the last text is
     * still being cleaned, and an accent ring for a few seconds after a session failed.
     */
    public void setVoiceState(final dev.flowtype.ime.Dictation.State state, final float level) {
        final boolean changed = state != mVoiceState || mVoiceBackground == null
                || mVoiceKeyOpen != mVoiceBar.isOpen();
        mVoiceState = state;
        mVoiceBar.setState(state, level);
        if (changed) styleVoiceKey();
    }

    private void styleVoiceKey() {
        mVoiceKeyOpen = mVoiceBar.isOpen();
        if (mVoiceBackground == null) {
            final android.graphics.drawable.GradientDrawable busy =
                    new android.graphics.drawable.GradientDrawable();
            busy.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            busy.setColor(dev.flowtype.ime.KeyboardStyle.accentColor(getContext()));
            busy.setAlpha(90);
            mVoiceBackground = circle(busy);
            mVoiceIdleTint = mVoiceKey.getImageTintList();
            final android.graphics.drawable.GradientDrawable failed =
                    new android.graphics.drawable.GradientDrawable();
            failed.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            failed.setStroke(Math.round(2 * getResources().getDisplayMetrics().density),
                    dev.flowtype.ime.KeyboardStyle.accentColor(getContext()));
            mVoiceErrorBackground = circle(failed);
        }
        // The same all along: a change would be spoken, into the open microphone or on top of what
        // Dictation.Said tells. What a double tap does says the rest.
        int description = R.string.flow_voice_mode;
        int click = R.string.flow_do_voice_start;
        android.graphics.drawable.Drawable background = mVoiceIdleBackground;
        android.content.res.ColorStateList tint = mVoiceIdleTint;
        if (mVoiceKeyOpen) {
            background = null;
            tint = android.content.res.ColorStateList.valueOf(mOnAccent);
        }
        switch (mVoiceState) {
            case IDLE:
                if (mVoiceKeyOpen) click = R.string.flow_do_voice_talk;
                break;
            case LISTENING:
                click = R.string.flow_do_voice_stop;
                break;
            case ERROR:
                description = R.string.flow_dictation_failed;
                if (!mVoiceKeyOpen) {
                    background = mVoiceErrorBackground;
                    tint = android.content.res.ColorStateList.valueOf(
                            dev.flowtype.ime.KeyboardStyle.accentColor(getContext()));
                }
                break;
            default:
                if (mVoiceKeyOpen) click = R.string.flow_do_voice_again;
                if (!mVoiceKeyOpen) background = mVoiceBackground;
                break;
        }
        mVoiceKey.setBackground(background);
        mVoiceKey.setImageTintList(tint);
        mVoiceKey.setContentDescription(getContext().getString(description));
        dev.flowtype.ime.ScreenReader.nameActions(mVoiceKey, click, mVoiceKeyOpen
                ? R.string.flow_do_voice_close : R.string.flow_do_voice_start);
    }

    /** As big as the one in voice mode, around the icon: the key itself isn't square. */
    private Drawable circle(final Drawable oval) {
        final int size = Math.round(32 * getResources().getDisplayMetrics().density);
        final android.graphics.drawable.LayerDrawable centred =
                new android.graphics.drawable.LayerDrawable(new Drawable[] { oval });
        centred.setLayerSize(0, size, size);
        centred.setLayerGravity(0, android.view.Gravity.CENTER);
        return centred;
    }

    private boolean mVoiceKeyOpen;
    private Drawable mVoiceBackground;
    private Drawable mVoiceErrorBackground;
    private android.content.res.ColorStateList mVoiceIdleTint;
    private android.graphics.drawable.Drawable mVoiceIdleBackground;

    // FlowType: the emoji search is in the strip's place.
    private boolean mReplaced;

    public void setReplaced(final boolean replaced) {
        mReplaced = replaced;
        setVisibility(replaced ? GONE : INVISIBLE);
    }

    public void updateVisibility(final boolean shouldBeVisible, final boolean isFullscreenMode) {
        // FlowType: a field with nothing to show here (a web address, a password) gets no empty row.
        setVisibility(shouldBeVisible && !mReplaced ? VISIBLE : GONE);
        final SettingsValues currentSettingsValues = Settings.getInstance().getCurrent();
        // A screen reader's double tap can't be held, while talking or before: it opens voice
        // mode itself (the click listener), and in voice mode the key is as with a hold.
        mVoiceBar.setMicKey(dev.flowtype.ime.ScreenReader.isOn(getContext())
                ? dev.flowtype.ime.Dictation.MIC_HOLD : currentSettingsValues.mMicKey);
        placeBar();
        styleTranslatorKey(mListener != null && mListener.isTranslatorOpen());
    }

    /** FlowType: in the accent while the translator is open, when a tap closes it. */
    private void styleTranslatorKey(final boolean open) {
        mTranslatorKey.setImageTintList(android.content.res.ColorStateList.valueOf(open
                ? dev.flowtype.ime.KeyboardStyle.accentColor(getContext())
                : dev.flowtype.ime.KeyboardStyle.color(getContext().getTheme(),
                        R.attr.flowStripIcon, Color.GRAY)));
        mTranslatorKey.setContentDescription(getResources().getString(open
                ? R.string.flow_translator_close : R.string.flow_translator_open));
    }

    // FlowType: the bar's keys, in the places the user gave them (dev.flowtype.ime.KeyWidths):
    // its own buttons, and keys of the keyboard put up here. The suggestions get the rest.
    private com.android.inputmethod.keyboard.Keyboard mBarKeyboard;
    /** The keys that have no button of their own here, by id. */
    private final java.util.LinkedHashMap<String, View> mBarKeys = new java.util.LinkedHashMap<>();
    private String mBarPlaced;
    private dev.flowtype.ime.KeyWidths.Edits mBarEdits = new dev.flowtype.ime.KeyWidths.Edits();
    private Object[] mBarSeen;
    /** The widest stretch of free places, where the chips and notices go: left and right edge. */
    private float mFreeLeft, mFreeRight = -1;

    /** The letters keyboard now shown. Other keyboards leave the bar as the letters have it. */
    public void setBarKeyboard(final com.android.inputmethod.keyboard.Keyboard keyboard) {
        if (keyboard == null || keyboard.mFlowRows.isEmpty()) return;
        mBarKeyboard = keyboard;
        // The user's changes are read here only: the editor loads the keyboard again after each.
        mBarEdits = dev.flowtype.ime.KeyWidths.load(getContext(), keyboard.mId.mIsSplitLayout);
        mBarSeen = null;
        placeBar();
    }

    private boolean mHoldsKeys;

    /**
     * Whether the user put keys up here that are not the bar's own buttons. The bar then shows
     * in every field, also where there are no suggestions: the keys are nowhere else.
     */
    public boolean holdsKeys() {
        return mHoldsKeys;
    }

    public boolean isVoiceModeOpen() {
        return mVoiceBar.isOpen();
    }

    private View extraView(final String id) {
        switch (id) {
            case dev.flowtype.ime.KeyWidths.EXTRA_LAYOUT: return mPlacementKey;
            case dev.flowtype.ime.KeyWidths.EXTRA_CLIPBOARD: return mClipboardKey;
            case dev.flowtype.ime.KeyWidths.EXTRA_TRANSLATOR: return mTranslatorKey;
            case dev.flowtype.ime.KeyWidths.EXTRA_MIC: return mVoiceKey;
            default: return null;
        }
    }

    private void placeBar() {
        final com.android.inputmethod.keyboard.Keyboard keyboard = mBarKeyboard;
        final int width = getWidth();
        if (keyboard == null) return;
        final java.util.List<dev.flowtype.ime.KeyWidths.Row> rows = keyboard.mFlowRows;
        final dev.flowtype.ime.KeyWidths.Edits edits = mBarEdits;
        final java.util.List<String> offered = dev.flowtype.ime.BarKeys.offered();
        // Called with every new set of suggestions: nothing to do unless one of these changed.
        final Object[] seen = { keyboard, width, offered, mVoiceBar.isOpen() };
        if (mBarSeen != null && seen[0] == mBarSeen[0] && seen[1].equals(mBarSeen[1])
                && seen[2] == mBarSeen[2] && seen[3].equals(mBarSeen[3])) {
            return;
        }
        mBarSeen = seen;
        mHoldsKeys = false;
        for (final String id : edits.bar.values()) {
            if (extraView(id) == null) mHoldsKeys = true;
        }
        if (width <= 0 || keyboard.mOccupiedWidth <= 0) return;
        final java.util.HashMap<String, dev.flowtype.ime.KeyWidths.Item> items =
                new java.util.HashMap<>();
        for (final dev.flowtype.ime.KeyWidths.Row row : rows) {
            for (final dev.flowtype.ime.KeyWidths.Item item : row.items) {
                if (dev.flowtype.ime.KeyWidths.mayGoInBar(item)) items.put(item.id, item);
            }
        }
        final float scale = width / (float) keyboard.mOccupiedWidth;
        final float[] grid = dev.flowtype.ime.KeyWidths.barGrid(rows.get(0).left * scale,
                rows.get(0).right * scale, keyboard.mFlowGuestWidth * scale);
        final int places = (int) grid[2];
        final java.util.Map<Integer, String> bar = dev.flowtype.ime.KeyWidths.barPlaces(edits,
                offered, items.keySet(), places);
        // In voice mode the mic is what there is to press: at the right end if it is not up here.
        final boolean voice = mVoiceBar.isOpen();
        if (voice && !bar.containsValue(dev.flowtype.ime.KeyWidths.EXTRA_MIC)) {
            int at = places - 1;
            while (at > 0 && bar.containsKey(at)) at--;
            bar.put(at, dev.flowtype.ime.KeyWidths.EXTRA_MIC);
        }
        final StringBuilder placed = new StringBuilder().append(width).append(' ')
                .append(java.util.Arrays.toString(grid)).append(bar)
                .append(System.identityHashCode(keyboard.mIconsSet));
        for (final String id : bar.values()) {
            final dev.flowtype.ime.KeyWidths.Item item = items.get(id);
            if (item != null) placed.append(item.code).append(item.icon).append(item.label);
        }
        if (placed.toString().equals(mBarPlaced)) return;
        mBarPlaced = placed.toString();

        for (final String id : dev.flowtype.ime.KeyWidths.EXTRAS) {
            if (extraView(id) != null) extraView(id).setVisibility(GONE);
        }
        for (final View view : mBarKeys.values()) removeView(view);
        mBarKeys.clear();
        final boolean[] taken = new boolean[places];
        float micCentre = width - grid[1] / 2;
        for (final java.util.Map.Entry<Integer, String> at : bar.entrySet()) {
            final String id = at.getValue();
            View view = extraView(id);
            if (view == null) {
                dev.flowtype.ime.KeyWidths.Item item = items.get(id);
                if (item == null) { // the Globe key
                    final dev.flowtype.ime.KeyWidths.Item extra =
                            dev.flowtype.ime.KeyWidths.extra(id, grid[1]);
                    item = new dev.flowtype.ime.KeyWidths.Item(id, false, true, 0, grid[1],
                            extra.label, true, extra.code, null,
                            com.android.inputmethod.keyboard.internal.KeyboardIconsSet
                                    .flowIconId(extra.code));
                }
                view = barKey(item, keyboard);
                mBarKeys.put(id, view);
                addView(view, indexOfChild(mVoiceBar)); // under voice mode's bar
                view.setTranslationY(mPlacementKey.getTranslationY());
                view.setEnabled(!voice);
                dev.flowtype.ime.ScreenReader.cover(view, voice);
            }
            final float left = grid[0] + at.getKey() * grid[1];
            final LayoutParams place = new LayoutParams(Math.round(grid[1]),
                    LayoutParams.MATCH_PARENT);
            place.addRule(ALIGN_PARENT_LEFT);
            place.leftMargin = Math.round(left);
            view.setLayoutParams(place);
            view.setVisibility(VISIBLE);
            taken[at.getKey()] = true;
            if (view == mVoiceKey) micCentre = left + grid[1] / 2;
        }
        mVoiceBar.setKey(micCentre, grid[1]);

        final float[][] free = dev.flowtype.ime.BarWords.usable(taken, grid[0], grid[1], 2);
        float left = 0, right = 0;
        for (final float[] stretch : free) {
            if (stretch[1] > right - left) {
                left = stretch[0];
                right = stretch[0] + stretch[1];
            }
        }
        // Up to the bar's own edges, past the keyboard's padding.
        if (left <= grid[0] + 0.5f) left = 0;
        if (right >= grid[0] + places * grid[1] - 0.5f) right = width;
        mFreeLeft = left;
        mFreeRight = right;
        final dev.flowtype.ime.BarWords words = (dev.flowtype.ime.BarWords) mSuggestionsStrip;
        final LayoutParams wordsPlace = (LayoutParams) words.getLayoutParams();
        final boolean divided = free.length > 1;
        wordsPlace.leftMargin = divided ? 0 : Math.round(left);
        wordsPlace.rightMargin = divided ? 0 : Math.round(width - right);
        words.setLayoutParams(wordsPlace);
        words.setStretches(divided ? free : null);
        final LayoutParams notice = (LayoutParams) mImportantNoticeStrip.getLayoutParams();
        notice.leftMargin = Math.round(left);
        notice.rightMargin = Math.round(width - right);
        mImportantNoticeStrip.setLayoutParams(notice);
        placeChips();
        // The words were made to fit the room there was before.
        if (mSuggestedWords != null && !mSuggestedWords.isEmpty() && words.getChildCount() > 0
                && !isOffering()) {
            post(() -> {
                if (mSuggestedWords != null && mPasteShown == null) {
                    setSuggestions(mSuggestedWords, mLastRtl);
                }
            });
        }
    }

    /** The chips are where the widest stretch of suggestions is. */
    private void placeChips() {
        if (mFreeRight < 0) return;
        final float dp = getResources().getDisplayMetrics().density;
        final int pastRight = Math.round(getWidth() - mFreeRight + 4 * dp);
        final LayoutParams edit = (LayoutParams) mEditChip.getLayoutParams();
        edit.rightMargin = pastRight;
        mEditChip.setLayoutParams(edit);
        final LayoutParams undo = (LayoutParams) mUndoChip.getLayoutParams();
        undo.leftMargin = Math.round(mFreeLeft + 4 * dp);
        // Up to the edit chip while that is there.
        undo.rightMargin = mEditChip.getVisibility() == VISIBLE ? Math.round(4 * dp) : pastRight;
        mUndoChip.setLayoutParams(undo);
    }

    /** A key of the keyboard as a button of the bar: its icon or label, in the bar's colour. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private View barKey(final dev.flowtype.ime.KeyWidths.Item item,
            final com.android.inputmethod.keyboard.Keyboard keyboard) {
        final Context context = getContext();
        final int color = dev.flowtype.ime.KeyboardStyle.color(context.getTheme(),
                R.attr.flowStripIcon, Color.GRAY);
        final Drawable icon = item.icon != 0 ? keyboard.mIconsSet.getIconDrawable(item.icon) : null;
        final View view;
        if (icon != null && icon.getConstantState() != null) {
            final ImageButton button = new ImageButton(context, null, R.attr.suggestionWordStyle);
            final Drawable own = icon.getConstantState().newDrawable(getResources()).mutate();
            own.setTint(color);
            button.setImageDrawable(own);
            view = button;
        } else {
            final TextView label = new TextView(context, null, R.attr.suggestionWordStyle);
            label.setText(item.label);
            label.setTextColor(color);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, item.label.length() > 1 ? 15 : 20);
            label.setTypeface(dev.flowtype.ime.KeyboardStyle.typeface(context));
            label.setGravity(android.view.Gravity.CENTER);
            label.setSingleLine(true);
            label.setPadding(0, 0, 0, 0);
            view = label;
        }
        view.setContentDescription(
                com.android.inputmethod.accessibility.AccessibilityUtils.spokenLabel(context,
                        dev.flowtype.ime.KeyWidths.name(item)));
        view.setTag(item);
        view.setClickable(true);
        view.setOnClickListener(this); // a screen reader's double tap
        final int[] repeats = new int[1];
        final Runnable[] repeat = new Runnable[1];
        repeat[0] = () -> {
            repeats[0]++;
            mListener.onBarKeyDown(item.code, repeats[0]);
            mListener.onBarKeyType(item.code, item.text, true);
            view.postDelayed(repeat[0], 50);
        };
        view.setOnTouchListener((v, e) -> {
            if (!v.isEnabled()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    repeats[0] = 0;
                    mListener.onBarKeyDown(item.code, 0);
                    if (item.code == Constants.CODE_DELETE) v.postDelayed(repeat[0], 400);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    v.removeCallbacks(repeat[0]);
                    final boolean inside = e.getActionMasked() == MotionEvent.ACTION_UP
                            && e.getX() >= 0 && e.getX() <= v.getWidth()
                            && e.getY() >= -v.getHeight() && e.getY() <= 2 * v.getHeight();
                    if (inside && repeats[0] == 0) {
                        mListener.onBarKeyType(item.code, item.text, false);
                    }
                    mListener.onBarKeyUp(item.code);
                    return true;
                default:
                    return true;
            }
        });
        return view;
    }

    /** The paste button's text while it is in the suggestions' place, else null. */
    private String mPasteShown;
    private boolean mLastRtl;

    public void setSuggestions(final SuggestedWords suggestedWords, final boolean isRtlLanguage) {
        clear();
        mStripVisibilityGroup.setLayoutDirection(isRtlLanguage);
        mSuggestedWords = suggestedWords;
        mLastRtl = isRtlLanguage;
        mStartIndexOfMoreSuggestions = mLayoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
                getContext(), mSuggestedWords, mSuggestionsStrip, this);
        mStripVisibilityGroup.showSuggestionsStrip();
    }

    /**
     * FlowType: a button in the middle of the strip that pastes [text], the copied text that is what
     * the field asks for, until the suggestions change.
     */
    public void offerPaste(final String text) {
        final TextView button = stripButton(R.drawable.flow_ic_clipboard, mUndoIconColor);
        button.setText(text);
        button.setContentDescription(getContext().getString(R.string.flow_clipboard_paste, text));
        button.setOnClickListener(v -> {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    Constants.CODE_UNSPECIFIED, this);
            mListener.pasteOffered();
        });
        mSuggestionsStrip.removeAllViews();
        mPasteShown = text;
        ((android.widget.LinearLayout) mSuggestionsStrip)
                .setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        mSuggestionsStrip.addView(button, stripButtonPlace());
    }

    /**
     * Futhok: a button in the middle of the empty strip that turns autocorrect on or off in a field whose
     * app asks for none (dev.flowtype.ime.FieldCorrection). [small]: only its icon, before the paste button.
     */
    public void offerCorrection(final boolean on, final boolean small) {
        if (!small) mSuggestionsStrip.removeAllViews(); // the dividers between words
        final TextView button = stripButton(R.drawable.flow_ic_autocorrect,
                on ? mUndoIconColor : mUndoOutline);
        final String state = getContext().getString(
                on ? R.string.flow_correction_on : R.string.flow_correction_off);
        if (small) {
            button.setCompoundDrawablePadding(0);
            button.setPadding(button.getPaddingLeft(), 0, button.getPaddingLeft(), 0);
        } else {
            button.setText(state);
        }
        button.setContentDescription(state);
        dev.flowtype.ime.ScreenReader.actAs(button, android.widget.Button.class);
        dev.flowtype.ime.ScreenReader.nameActions(button, on ? R.string.flow_do_correction_off
                : R.string.flow_do_correction_on, 0);
        button.setOnClickListener(v -> {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    Constants.CODE_UNSPECIFIED, this);
            mListener.toggleFieldCorrection();
        });
        ((android.widget.LinearLayout) mSuggestionsStrip)
                .setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        mSuggestionsStrip.addView(button, 0, stripButtonPlace());
    }

    private android.widget.LinearLayout.LayoutParams stripButtonPlace() {
        final float dp = getResources().getDisplayMetrics().density;
        final android.widget.LinearLayout.LayoutParams place =
                new android.widget.LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,
                        LayoutParams.MATCH_PARENT);
        place.setMargins(Math.round(4 * dp), Math.round(5 * dp), Math.round(4 * dp),
                Math.round(5 * dp));
        return place;
    }

    /** An outlined button of the strip, with an icon before its text. */
    private TextView stripButton(final int iconId, final int iconColor) {
        final float dp = getResources().getDisplayMetrics().density;
        final TextView button = new TextView(getContext());
        final android.graphics.drawable.GradientDrawable outline =
                new android.graphics.drawable.GradientDrawable();
        outline.setCornerRadius(8 * dp);
        outline.setStroke(Math.round(dp), mUndoOutline);
        button.setBackground(outline);
        button.setTypeface(dev.flowtype.ime.KeyboardStyle.typeface(getContext()));
        button.setTextColor(mUndoColor);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setGravity(android.view.Gravity.CENTER_VERTICAL);
        button.setPadding(Math.round(10 * dp), 0, Math.round(12 * dp), 0);
        final Drawable icon = getContext().getDrawable(iconId).mutate();
        icon.setTint(iconColor);
        icon.setBounds(0, 0, Math.round(18 * dp), Math.round(18 * dp));
        button.setCompoundDrawablesRelative(icon, null, null, null);
        button.setCompoundDrawablePadding(Math.round(8 * dp));
        return button;
    }

    /**
     * FlowType: shows [emoji] for the word just typed in place of the last suggestion, until the
     * suggestions change.
     */
    public void suggestEmoji(final String emoji) {
        final int last = mSuggestionsStrip.getChildCount() - 1;
        if (last < 0) return;
        final dev.flowtype.ime.EmojiCell cell = new dev.flowtype.ime.EmojiCell(getContext(),
                mUndoChip.getCurrentTextColor(), mUndoChip.getCurrentTextColor());
        cell.show(emoji, null, 22 * getResources().getDisplayMetrics().density);
        cell.setContentDescription(getContext().getString(R.string.flow_emoji_suggestion, emoji));
        cell.setOnClickListener(v -> {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    Constants.CODE_UNSPECIFIED, this);
            mListener.pickSuggestedEmoji(emoji);
        });
        final android.widget.LinearLayout.LayoutParams place;
        if (last == 0) {
            // One long word fills the strip: the emoji goes next to it.
            place = new android.widget.LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 0.2f);
        } else {
            place = new android.widget.LinearLayout.LayoutParams(
                    (android.widget.LinearLayout.LayoutParams)
                            mSuggestionsStrip.getChildAt(last).getLayoutParams());
            mSuggestionsStrip.removeViewAt(last);
        }
        mSuggestionsStrip.addView(cell, place);
    }

    public void setMoreSuggestionsHeight(final int remainingHeight) {
        mLayoutHelper.setMoreSuggestionsHeight(remainingHeight);
    }

    // This method checks if we should show the important notice (checks on permanent storage if
    // it has been shown once already or not, and if in the setup wizard). If applicable, it shows
    // the notice. In all cases, it returns true if it was shown, false otherwise.
    public boolean maybeShowImportantNoticeTitle() {
        final SettingsValues currentSettingsValues = Settings.getInstance().getCurrent();
        if (!ImportantNoticeUtils.shouldShowImportantNotice(getContext(), currentSettingsValues)) {
            return false;
        }
        if (getWidth() <= 0) {
            return false;
        }
        final String importantNoticeTitle = ImportantNoticeUtils.getSuggestContactsNoticeTitle(
                getContext());
        if (TextUtils.isEmpty(importantNoticeTitle)) {
            return false;
        }
        if (isShowingMoreSuggestionPanel()) {
            dismissMoreSuggestionsPanel();
        }
        mLayoutHelper.layoutImportantNotice(mImportantNoticeStrip, importantNoticeTitle);
        mStripVisibilityGroup.showImportantNoticeStrip();
        mImportantNoticeStrip.setOnClickListener(this);
        return true;
    }

    public void clear() {
        mPasteShown = null;
        mSuggestionsStrip.removeAllViews();
        removeAllDebugInfoViews();
        mStripVisibilityGroup.showSuggestionsStrip();
        dismissMoreSuggestionsPanel();
    }

    private void removeAllDebugInfoViews() {
        // The debug info views may be placed as children views of this {@link SuggestionStripView}.
        for (final View debugInfoView : mDebugInfoViews) {
            final ViewParent parent = debugInfoView.getParent();
            if (parent instanceof ViewGroup) {
                ((ViewGroup)parent).removeView(debugInfoView);
            }
        }
    }

    private final MoreSuggestionsListener mMoreSuggestionsListener = new MoreSuggestionsListener() {
        @Override
        public void onSuggestionSelected(final SuggestedWordInfo wordInfo) {
            mListener.pickSuggestionManually(wordInfo);
            dismissMoreSuggestionsPanel();
        }

        @Override
        public void onCancelInput() {
            dismissMoreSuggestionsPanel();
        }
    };

    private final MoreKeysPanel.Controller mMoreSuggestionsController =
            new MoreKeysPanel.Controller() {
        @Override
        public void onDismissMoreKeysPanel() {
            mMainKeyboardView.onDismissMoreKeysPanel();
        }

        @Override
        public void onShowMoreKeysPanel(final MoreKeysPanel panel) {
            mMainKeyboardView.onShowMoreKeysPanel(panel);
        }

        @Override
        public void onCancelMoreKeysPanel() {
            dismissMoreSuggestionsPanel();
        }
    };

    public boolean isShowingMoreSuggestionPanel() {
        return mMoreSuggestionsView.isShowingInParent();
    }

    public void dismissMoreSuggestionsPanel() {
        mMoreSuggestionsView.dismissMoreKeysPanel();
    }

    @Override
    public boolean onLongClick(final View view) {
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                Constants.NOT_A_CODE, this);
        return showMoreSuggestions();
    }

    boolean showMoreSuggestions() {
        final Keyboard parentKeyboard = mMainKeyboardView.getKeyboard();
        if (parentKeyboard == null) {
            return false;
        }
        final SuggestionStripLayoutHelper layoutHelper = mLayoutHelper;
        if (mSuggestedWords.size() <= mStartIndexOfMoreSuggestions) {
            return false;
        }
        final int stripWidth = getWidth();
        final View container = mMoreSuggestionsContainer;
        final int maxWidth = stripWidth - container.getPaddingLeft() - container.getPaddingRight();
        final MoreSuggestions.Builder builder = mMoreSuggestionsBuilder;
        builder.layout(mSuggestedWords, mStartIndexOfMoreSuggestions, maxWidth,
                (int)(maxWidth * layoutHelper.mMinMoreSuggestionsWidth),
                layoutHelper.getMaxMoreSuggestionsRow(), parentKeyboard);
        mMoreSuggestionsView.setKeyboard(builder.build());
        container.measure(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        final MoreKeysPanel moreKeysPanel = mMoreSuggestionsView;
        final int pointX = stripWidth / 2;
        final int pointY = -layoutHelper.mMoreSuggestionsBottomGap;
        moreKeysPanel.showMoreKeysPanel(this, mMoreSuggestionsController, pointX, pointY,
                mMoreSuggestionsListener);
        mOriginX = mLastX;
        mOriginY = mLastY;
        for (int i = 0; i < mStartIndexOfMoreSuggestions; i++) {
            mWordViews.get(i).setPressed(false);
        }
        return true;
    }

    // Working variables for {@link onInterceptTouchEvent(MotionEvent)} and
    // {@link onTouchEvent(MotionEvent)}.
    private int mLastX;
    private int mLastY;
    private int mOriginX;
    private int mOriginY;
    private final int mMoreSuggestionsModalTolerance;
    private boolean mNeedsToTransformTouchEventToHoverEvent;
    private boolean mIsDispatchingHoverEventToMoreSuggestions;
    private final GestureDetector mMoreSuggestionsSlidingDetector;
    private final GestureDetector.OnGestureListener mMoreSuggestionsSlidingListener =
            new GestureDetector.SimpleOnGestureListener() {
        @Override
        public boolean onScroll(MotionEvent down, MotionEvent me, float deltaX, float deltaY) {
            if (down == null) {
                return false;
            }
            final float dy = me.getY() - down.getY();
            if (deltaY > 0 && dy < 0) {
                return showMoreSuggestions();
            }
            return false;
        }
    };

    @Override
    public boolean onInterceptTouchEvent(final MotionEvent me) {
        if (mStripVisibilityGroup.isShowingImportantNoticeStrip()) {
            return false;
        }
        // Detecting sliding up finger to show {@link MoreSuggestionsView}.
        if (!mMoreSuggestionsView.isShowingInParent()) {
            mLastX = (int)me.getX();
            mLastY = (int)me.getY();
            return mMoreSuggestionsSlidingDetector.onTouchEvent(me);
        }
        if (mMoreSuggestionsView.isInModalMode()) {
            return false;
        }

        final int action = me.getAction();
        final int index = me.getActionIndex();
        final int x = (int)me.getX(index);
        final int y = (int)me.getY(index);
        if (Math.abs(x - mOriginX) >= mMoreSuggestionsModalTolerance
                || mOriginY - y >= mMoreSuggestionsModalTolerance) {
            // Decided to be in the sliding suggestion mode only when the touch point has been moved
            // upward. Further {@link MotionEvent}s will be delivered to
            // {@link #onTouchEvent(MotionEvent)}.
            mNeedsToTransformTouchEventToHoverEvent =
                    AccessibilityUtils.getInstance().isTouchExplorationEnabled();
            mIsDispatchingHoverEventToMoreSuggestions = false;
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            // Decided to be in the modal input mode.
            mMoreSuggestionsView.setModalMode();
        }
        return false;
    }

    @Override
    public boolean dispatchPopulateAccessibilityEvent(final AccessibilityEvent event) {
        // Don't populate accessibility event with suggested words and voice key.
        return true;
    }

    @Override
    public boolean onTouchEvent(final MotionEvent me) {
        if (!mMoreSuggestionsView.isShowingInParent()) {
            // Ignore any touch event while more suggestions panel hasn't been shown.
            // Detecting sliding up is done at {@link #onInterceptTouchEvent}.
            return true;
        }
        // In the sliding input mode. {@link MotionEvent} should be forwarded to
        // {@link MoreSuggestionsView}.
        final int index = me.getActionIndex();
        final int x = mMoreSuggestionsView.translateX((int)me.getX(index));
        final int y = mMoreSuggestionsView.translateY((int)me.getY(index));
        me.setLocation(x, y);
        if (!mNeedsToTransformTouchEventToHoverEvent) {
            mMoreSuggestionsView.onTouchEvent(me);
            return true;
        }
        // In sliding suggestion mode with accessibility mode on, a touch event should be
        // transformed to a hover event.
        final int width = mMoreSuggestionsView.getWidth();
        final int height = mMoreSuggestionsView.getHeight();
        final boolean onMoreSuggestions = (x >= 0 && x < width && y >= 0 && y < height);
        if (!onMoreSuggestions && !mIsDispatchingHoverEventToMoreSuggestions) {
            // Just drop this touch event because dispatching hover event isn't started yet and
            // the touch event isn't on {@link MoreSuggestionsView}.
            return true;
        }
        final int hoverAction;
        if (onMoreSuggestions && !mIsDispatchingHoverEventToMoreSuggestions) {
            // Transform this touch event to a hover enter event and start dispatching a hover
            // event to {@link MoreSuggestionsView}.
            mIsDispatchingHoverEventToMoreSuggestions = true;
            hoverAction = MotionEvent.ACTION_HOVER_ENTER;
        } else if (me.getActionMasked() == MotionEvent.ACTION_UP) {
            // Transform this touch event to a hover exit event and stop dispatching a hover event
            // after this.
            mIsDispatchingHoverEventToMoreSuggestions = false;
            mNeedsToTransformTouchEventToHoverEvent = false;
            hoverAction = MotionEvent.ACTION_HOVER_EXIT;
        } else {
            // Transform this touch event to a hover move event.
            hoverAction = MotionEvent.ACTION_HOVER_MOVE;
        }
        me.setAction(hoverAction);
        mMoreSuggestionsView.onHoverEvent(me);
        return true;
    }

    @Override
    public void onClick(final View view) {
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                Constants.CODE_UNSPECIFIED, this);
        if (view == mImportantNoticeStrip) {
            mListener.showImportantNoticeContents();
            return;
        }
        if (view == mUndoChip) {
            mListener.undoDictationCleanup();
            return;
        }
        if (view == mPlacementKey) {
            mListener.startPlacementEditor();
            return;
        }
        if (view.getTag() instanceof dev.flowtype.ime.KeyWidths.Item) {
            // A screen reader's double tap on a key of the keyboard up here.
            final dev.flowtype.ime.KeyWidths.Item item =
                    (dev.flowtype.ime.KeyWidths.Item) view.getTag();
            mListener.onBarKeyDown(item.code, 0);
            mListener.onBarKeyType(item.code, item.text, false);
            mListener.onBarKeyUp(item.code);
            return;
        }
        if (view == mClipboardKey) {
            mListener.openClipboard();
            return;
        }
        if (view == mTranslatorKey) {
            mListener.toggleTranslator();
            return;
        }
        final Object tag = view.getTag();
        // {@link Integer} tag is set at
        // {@link SuggestionStripLayoutHelper#setupWordViewsTextAndColor(SuggestedWords,int)} and
        // {@link SuggestionStripLayoutHelper#layoutPunctuationSuggestions(SuggestedWords,ViewGroup}
        if (tag instanceof Integer) {
            final int index = (Integer) tag;
            if (index >= mSuggestedWords.size()) {
                return;
            }
            final SuggestedWordInfo wordInfo = mSuggestedWords.getInfo(index);
            mListener.pickSuggestionManually(wordInfo);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        dismissMoreSuggestionsPanel();
    }

    @Override
    protected void onSizeChanged(final int w, final int h, final int oldw, final int oldh) {
        // Called by the framework when the size is known. Show the important notice if applicable.
        // This may be overriden by showing suggestions later, if applicable.
        if (oldw <= 0 && w > 0) {
            maybeShowImportantNoticeTitle();
        }
        if (w != oldw) post(this::placeBar); // FlowType: the bar's places are parts of its width
    }
}
