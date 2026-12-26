/*
 * Copyright (C) 2008 The Android Open Source Project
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

package com.android.inputmethod.latin;

import static com.android.inputmethod.latin.common.Constants.ImeOption.FORCE_ASCII;
import static com.android.inputmethod.latin.common.Constants.ImeOption.NO_MICROPHONE;
import static com.android.inputmethod.latin.common.Constants.ImeOption.NO_MICROPHONE_COMPAT;

import android.Manifest.permission;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.DialogInterface.OnClickListener;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.os.Build;
import android.os.Debug;
import android.os.IBinder;
import android.os.Message;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.util.Log;
import android.util.PrintWriterPrinter;
import android.util.Printer;
import android.util.SparseArray;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodSubtype;

import androidx.annotation.NonNull;

import com.android.inputmethod.accessibility.AccessibilityUtils;
import com.android.inputmethod.annotations.UsedForTesting;
import com.android.inputmethod.compat.BuildCompatUtils;
import com.android.inputmethod.compat.EditorInfoCompatUtils;
import com.android.inputmethod.compat.InputMethodServiceCompatUtils;
import com.android.inputmethod.compat.ViewOutlineProviderCompatUtils;
import com.android.inputmethod.compat.ViewOutlineProviderCompatUtils.InsetsUpdater;
import com.android.inputmethod.event.Event;
import com.android.inputmethod.event.HardwareEventDecoder;
import com.android.inputmethod.event.HardwareKeyboardEventDecoder;
import com.android.inputmethod.event.InputTransaction;
import com.android.inputmethod.keyboard.Keyboard;
import com.android.inputmethod.keyboard.KeyboardActionListener;
import com.android.inputmethod.keyboard.KeyboardId;
import com.android.inputmethod.keyboard.KeyboardSwitcher;
import com.android.inputmethod.keyboard.MainKeyboardView;
import com.android.inputmethod.latin.Suggest.OnGetSuggestedWordsCallback;
import com.android.inputmethod.latin.SuggestedWords.SuggestedWordInfo;
import com.android.inputmethod.latin.common.Constants;
import com.android.inputmethod.latin.common.CoordinateUtils;
import com.android.inputmethod.latin.common.InputPointers;
import com.android.inputmethod.latin.define.DebugFlags;
import com.android.inputmethod.latin.define.ProductionFlags;
import com.android.inputmethod.latin.inputlogic.InputLogic;
import com.android.inputmethod.latin.permissions.PermissionsManager;
import com.android.inputmethod.latin.personalization.PersonalizationHelper;
import com.android.inputmethod.latin.settings.Settings;
import com.android.inputmethod.latin.settings.SettingsActivity;
import com.android.inputmethod.latin.settings.SettingsValues;
import com.android.inputmethod.latin.suggestions.SuggestionStripView;
import com.android.inputmethod.latin.suggestions.SuggestionStripViewAccessor;
import com.android.inputmethod.latin.touchinputconsumer.GestureConsumer;
import com.android.inputmethod.latin.utils.ApplicationUtils;
import com.android.inputmethod.latin.utils.DialogUtils;
import com.android.inputmethod.latin.utils.ImportantNoticeUtils;
import com.android.inputmethod.latin.utils.IntentUtils;
import com.android.inputmethod.latin.utils.JniUtils;
import com.android.inputmethod.latin.utils.LeakGuardHandlerWrapper;
import com.android.inputmethod.latin.utils.StatsUtils;
import com.android.inputmethod.latin.utils.StatsUtilsManager;
import com.android.inputmethod.latin.utils.SubtypeLocaleUtils;
import com.android.inputmethod.latin.utils.ViewLayoutUtils;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Input method implementation for Qwerty'ish keyboard.
 */
public class LatinIME extends InputMethodService implements KeyboardActionListener,
        SuggestionStripView.Listener, SuggestionStripViewAccessor,
        DictionaryFacilitator.DictionaryInitializationListener,
        PermissionsManager.PermissionsResultCallback {
    static final String TAG = LatinIME.class.getSimpleName();
    private static final boolean TRACE = false;

    private static final int PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT = 2;
    private static final int PENDING_IMS_CALLBACK_DURATION_MILLIS = 800;
    static final long DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS = TimeUnit.SECONDS.toMillis(2);
    static final long DELAY_DEALLOCATE_MEMORY_MILLIS = TimeUnit.SECONDS.toMillis(10);

    /**
     * A broadcast intent action to hide the software keyboard.
     */
    static final String ACTION_HIDE_SOFT_INPUT =
            "com.android.inputmethod.latin.HIDE_SOFT_INPUT";

    /**
     * A custom permission for external apps to send {@link #ACTION_HIDE_SOFT_INPUT}.
     */
    static final String PERMISSION_HIDE_SOFT_INPUT =
            "com.android.inputmethod.latin.HIDE_SOFT_INPUT";

    /**
     * The name of the scheme used by the Package Manager to warn of a new package installation,
     * replacement or removal.
     */
    private static final String SCHEME_PACKAGE = "package";

    final Settings mSettings;
    private final DictionaryFacilitator mDictionaryFacilitator =
            DictionaryFacilitatorProvider.getDictionaryFacilitator(
                    false /* isNeededForSpellChecking */);
    final InputLogic mInputLogic = new InputLogic(this /* LatinIME */,
            this /* SuggestionStripViewAccessor */, mDictionaryFacilitator);
    // We expect to have only one decoder in almost all cases, hence the default capacity of 1.
    // If it turns out we need several, it will get grown seamlessly.
    final SparseArray<HardwareEventDecoder> mHardwareEventDecoders = new SparseArray<>(1);

    // TODO: Move these {@link View}s to {@link KeyboardSwitcher}.
    private View mInputView;
    private InsetsUpdater mInsetsUpdater;
    private SuggestionStripView mSuggestionStripView;
    // FlowType: the mic key's dictation (dev.flowtype.ime.Dictation).
    private dev.flowtype.ime.Dictation mDictation;
    private final dev.flowtype.ime.Dictation.Host mDictationHost =
            new dev.flowtype.ime.Dictation.Host() {
        @Override
        public void onDictationState(final dev.flowtype.ime.Dictation.State state,
                final float level) {
            if (mSuggestionStripView != null) mSuggestionStripView.setVoiceState(state, level);
            if (mSpeaker != null && state == dev.flowtype.ime.Dictation.State.STARTING) {
                mSpeaker.stop();
            }
            // A dictation and a translation can't have the model at once, and half a sentence isn't
            // worth translating.
            mTranslations.setHeld(state == dev.flowtype.ime.Dictation.State.STARTING
                    || state == dev.flowtype.ime.Dictation.State.LISTENING
                    || state == dev.flowtype.ime.Dictation.State.BUSY);
        }

        @Override
        public void onVoiceMode(final boolean on) {
            if (mSuggestionStripView != null) mSuggestionStripView.setVoiceMode(on);
        }

        @Override
        public void say(final dev.flowtype.ime.Dictation.Said what, final String text) {
            dev.flowtype.ime.ScreenReader.dictation(mSuggestionStripView, what, text,
                    !AccessibilityUtils.getInstance().shouldObscureInput(
                            getCurrentInputEditorInfo()));
        }

        @Override
        public void prepare() {
            // Right after input started, the word at the cursor would be taken up again a moment
            // later, and what is said would replace it.
            mHandler.cancelResumeSuggestions();
            mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        }

        @Override
        public CharSequence textBefore(final int length) {
            final CharSequence text = mInputLogic.mConnection.getTextBeforeCursor(length, 0);
            return text == null ? "" : text;
        }

        @Override
        public CharSequence textAfter(final int length) {
            final CharSequence text = mInputLogic.mConnection.getTextAfterCursor(length, 0);
            return text == null ? "" : text;
        }

        @Override
        public void show(final String text) {
            final RichInputConnection connection = mInputLogic.mConnection;
            connection.beginBatchEdit();
            connection.setComposingText(dev.flowtype.ime.DictationText.highlighted(text,
                    dev.flowtype.ime.KeyboardStyle.accentColor(mSuggestionStripView != null
                            ? mSuggestionStripView.getContext() : LatinIME.this)), 1);
            connection.endBatchEdit();
        }

        @Override
        public void commit(final String text) {
            final RichInputConnection connection = mInputLogic.mConnection;
            connection.beginBatchEdit();
            connection.commitText(text, 1);
            connection.endBatchEdit();
            mInputLogic.afterDictatedText();
            mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
        }

        @Override
        public void keep() {
            mInputLogic.mConnection.finishComposingText();
            mInputLogic.afterDictatedText();
            mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
        }

        @Override
        public boolean isLowerCaseWord(final String word) {
            return mDictionaryFacilitator.isValidSuggestionWord(word);
        }

        @Override
        public String withEmoji(final String text) {
            final dev.flowtype.ime.EmojiIndex index = dev.flowtype.ime.EmojiIndex.ifRead();
            if (index == null) return text;
            final dev.flowtype.ime.EmojiChoices choices = new dev.flowtype.ime.EmojiChoices(
                    dev.flowtype.ime.FlowPrefs.get(LatinIME.this));
            return dev.flowtype.ime.EmojiSpeech.replace(text, words -> {
                final dev.flowtype.ime.EmojiSet.Emoji emoji = index.search.spoken(words);
                return emoji == null ? null : choices.inChosenTone(emoji);
            });
        }

        @Override
        public boolean wantsCleanup() {
            // The cleanup has only been tested in English; other languages stay as they were said.
            if (isTranslating() && !mTranslatorLanguages.typesEnglish()) return false;
            return dev.flowtype.ime.Dictation.cleanupReady(
                    dev.flowtype.ime.FlowPrefs.get(LatinIME.this), LatinIME.this);
        }

        @Override
        public String ownLanguage() {
            return isTranslating() ? mTranslatorLanguages.ownSpeechModel() : null;
        }

        @Override
        public boolean languageReady(final String language) {
            return dev.flowtype.ime.Dictation.languageReady(LatinIME.this, language);
        }

        @Override
        public java.util.ArrayList<String> vocabulary() {
            return dev.flowtype.ime.VocabularyList.lines(
                    dev.flowtype.ime.FlowPrefs.get(LatinIME.this));
        }

        @Override
        public boolean isSingleLine() {
            return dev.flowtype.ime.Dictation.isSingleLine(getCurrentInputEditorInfo());
        }

        @Override
        public boolean isAddress() {
            return dev.flowtype.ime.Dictation.isAddress(getCurrentInputEditorInfo());
        }

        @Override
        public boolean holds(final String text) {
            final android.view.inputmethod.InputConnection field = getCurrentInputConnection();
            final CharSequence before = field == null ? null
                    : field.getTextBeforeCursor(text.length(), 0);
            return before != null && text.contentEquals(before);
        }

        @Override
        public void replace(final String old, final String text) {
            mInputLogic.replaceDictatedText(old, text);
            mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
        }

        @Override
        public void offerEdit(final boolean offer) {
            if (mSuggestionStripView != null) mSuggestionStripView.offerEdit(offer);
        }

        @Override
        public void offerUndo(final String raw) {
            if (mSuggestionStripView != null) mSuggestionStripView.offerUndo(raw);
        }
    };

    /** Which field the keyboard is in, so dictation knows when input moves to another one. */
    private static String dictationField(final EditorInfo editorInfo) {
        if (editorInfo == null) return "";
        return editorInfo.packageName + "/" + editorInfo.fieldId + "/" + editorInfo.fieldName
                + "/" + editorInfo.inputType;
    }

    /** Keys that don't change the text, so they don't end dictation. */
    private static boolean leavesTextAlone(final int keyCode) {
        switch (keyCode) {
            case Constants.CODE_SHIFT:
            case Constants.CODE_CAPSLOCK:
            case Constants.CODE_SWITCH_ALPHA_SYMBOL:
            case Constants.CODE_SYMBOL_SHIFT:
            case Constants.CODE_ALPHA_FROM_EMOJI:
            case Constants.CODE_EMOJI:
            case Constants.CODE_LANGUAGE_SWITCH:
            case Constants.CODE_SETTINGS:
                return true;
            default:
                return false;
        }
    }

    private RichInputMethodManager mRichImm;
    @UsedForTesting final KeyboardSwitcher mKeyboardSwitcher;
    private final SubtypeState mSubtypeState = new SubtypeState();
    private EmojiAltPhysicalKeyDetector mEmojiAltPhysicalKeyDetector;
    private StatsUtilsManager mStatsUtilsManager;
    // Working variable for {@link #startShowingInputView()} and
    // {@link #onEvaluateInputViewShown()}.
    private boolean mIsExecutingStartShowingInputView;

    // Used for re-initialize keyboard layout after onConfigurationChange.
    @Nullable private Context mDisplayContext;

    // Object for reacting to adding/removing a dictionary pack.

    private final BroadcastReceiver mDictionaryDumpBroadcastReceiver =
            new DictionaryDumpBroadcastReceiver(this);

    final static class HideSoftInputReceiver extends BroadcastReceiver {
        private final InputMethodService mIms;

        public HideSoftInputReceiver(InputMethodService ims) {
            mIms = ims;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            if (ACTION_HIDE_SOFT_INPUT.equals(action)) {
                mIms.requestHideSelf(0 /* flags */);
            } else {
                Log.e(TAG, "Unexpected intent " + intent);
            }
        }
    }
    final HideSoftInputReceiver mHideSoftInputReceiver = new HideSoftInputReceiver(this);

    private AlertDialog mOptionsDialog;

    private final boolean mIsHardwareAcceleratedDrawingEnabled;

    private GestureConsumer mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;

    public final UIHandler mHandler = new UIHandler(this);

    public static final class UIHandler extends LeakGuardHandlerWrapper<LatinIME> {
        private static final int MSG_UPDATE_SHIFT_STATE = 0;
        private static final int MSG_PENDING_IMS_CALLBACK = 1;
        private static final int MSG_UPDATE_SUGGESTION_STRIP = 2;
        private static final int MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP = 3;
        private static final int MSG_RESUME_SUGGESTIONS = 4;
        private static final int MSG_REOPEN_DICTIONARIES = 5;
        private static final int MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED = 6;
        private static final int MSG_RESET_CACHES = 7;
        private static final int MSG_WAIT_FOR_DICTIONARY_LOAD = 8;
        private static final int MSG_DEALLOCATE_MEMORY = 9;
        private static final int MSG_RESUME_SUGGESTIONS_FOR_START_INPUT = 10;
        private static final int MSG_SWITCH_LANGUAGE_AUTOMATICALLY = 11;
        // Update this when adding new messages
        private static final int MSG_LAST = MSG_SWITCH_LANGUAGE_AUTOMATICALLY;

        private static final int ARG1_NOT_GESTURE_INPUT = 0;
        private static final int ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT = 1;
        private static final int ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT = 2;
        private static final int ARG2_UNUSED = 0;
        private static final int ARG1_TRUE = 1;

        private int mDelayInMillisecondsToUpdateSuggestions;
        private int mDelayInMillisecondsToUpdateShiftState;

        public UIHandler(@Nonnull final LatinIME ownerInstance) {
            super(ownerInstance);
        }

        public void onCreate() {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            final Resources res = latinIme.getResources();
            mDelayInMillisecondsToUpdateSuggestions = res.getInteger(
                    R.integer.config_delay_in_milliseconds_to_update_suggestions);
            mDelayInMillisecondsToUpdateShiftState = res.getInteger(
                    R.integer.config_delay_in_milliseconds_to_update_shift_state);
        }

        @Override
        public void handleMessage(final Message msg) {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            final KeyboardSwitcher switcher = latinIme.mKeyboardSwitcher;
            switch (msg.what) {
            case MSG_UPDATE_SUGGESTION_STRIP:
                cancelUpdateSuggestionStrip();
                latinIme.mInputLogic.performUpdateSuggestionStripSync(
                        latinIme.mSettings.getCurrent(), msg.arg1 /* inputStyle */);
                break;
            case MSG_UPDATE_SHIFT_STATE:
                switcher.requestUpdatingShiftState(latinIme.getCurrentAutoCapsState(),
                        latinIme.getCurrentRecapitalizeState());
                break;
            case MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP:
                if (msg.arg1 == ARG1_NOT_GESTURE_INPUT) {
                    final SuggestedWords suggestedWords = (SuggestedWords) msg.obj;
                    latinIme.showSuggestionStrip(suggestedWords);
                } else {
                    latinIme.showGesturePreviewAndSuggestionStrip((SuggestedWords) msg.obj,
                            msg.arg1 == ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT);
                }
                break;
            case MSG_RESUME_SUGGESTIONS:
                latinIme.mInputLogic.restartSuggestionsOnWordTouchedByCursor(
                        latinIme.mSettings.getCurrent(), false /* forStartInput */,
                        latinIme.mKeyboardSwitcher.getCurrentKeyboardScriptId());
                break;
            case MSG_RESUME_SUGGESTIONS_FOR_START_INPUT:
                latinIme.mInputLogic.restartSuggestionsOnWordTouchedByCursor(
                        latinIme.mSettings.getCurrent(), true /* forStartInput */,
                        latinIme.mKeyboardSwitcher.getCurrentKeyboardScriptId());
                break;
            case MSG_REOPEN_DICTIONARIES:
                // We need to re-evaluate the currently composing word in case the script has
                // changed.
                postWaitForDictionaryLoad();
                latinIme.resetDictionaryFacilitatorIfNecessary();
                break;
            case MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED:
                final SuggestedWords suggestedWords = (SuggestedWords) msg.obj;
                latinIme.mInputLogic.onUpdateTailBatchInputCompleted(
                        latinIme.mSettings.getCurrent(),
                        suggestedWords, latinIme.mKeyboardSwitcher);
                latinIme.onTailBatchInputResultShown(suggestedWords);
                break;
            case MSG_RESET_CACHES:
                final SettingsValues settingsValues = latinIme.mSettings.getCurrent();
                if (latinIme.mInputLogic.retryResetCachesAndReturnSuccess(
                        msg.arg1 == ARG1_TRUE /* tryResumeSuggestions */,
                        msg.arg2 /* remainingTries */, this /* handler */)) {
                    // If we were able to reset the caches, then we can reload the keyboard.
                    // Otherwise, we'll do it when we can.
                    latinIme.mKeyboardSwitcher.loadKeyboard(latinIme.getCurrentInputEditorInfo(),
                            settingsValues, latinIme.getCurrentAutoCapsState(),
                            latinIme.getCurrentRecapitalizeState());
                }
                break;
            case MSG_WAIT_FOR_DICTIONARY_LOAD:
                Log.i(TAG, "Timeout waiting for dictionary load");
                break;
            case MSG_DEALLOCATE_MEMORY:
                latinIme.deallocateMemory();
                break;
            case MSG_SWITCH_LANGUAGE_AUTOMATICALLY:
                latinIme.switchLanguage((InputMethodSubtype)msg.obj);
                break;
            }
        }

        public void postUpdateSuggestionStrip(final int inputStyle) {
            sendMessageDelayed(obtainMessage(MSG_UPDATE_SUGGESTION_STRIP, inputStyle,
                    0 /* ignored */), mDelayInMillisecondsToUpdateSuggestions);
        }

        public void postReopenDictionaries() {
            sendMessage(obtainMessage(MSG_REOPEN_DICTIONARIES));
        }

        private void postResumeSuggestionsInternal(final boolean shouldDelay,
                final boolean forStartInput) {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            if (!latinIme.mSettings.getCurrent().isSuggestionsEnabledPerUserSettings()) {
                return;
            }
            removeMessages(MSG_RESUME_SUGGESTIONS);
            removeMessages(MSG_RESUME_SUGGESTIONS_FOR_START_INPUT);
            final int message = forStartInput ? MSG_RESUME_SUGGESTIONS_FOR_START_INPUT
                    : MSG_RESUME_SUGGESTIONS;
            if (shouldDelay) {
                sendMessageDelayed(obtainMessage(message),
                        mDelayInMillisecondsToUpdateSuggestions);
            } else {
                sendMessage(obtainMessage(message));
            }
        }

        public void cancelResumeSuggestions() {
            removeMessages(MSG_RESUME_SUGGESTIONS);
            removeMessages(MSG_RESUME_SUGGESTIONS_FOR_START_INPUT);
        }

        public void postResumeSuggestions(final boolean shouldDelay) {
            postResumeSuggestionsInternal(shouldDelay, false /* forStartInput */);
        }

        public void postResumeSuggestionsForStartInput(final boolean shouldDelay) {
            postResumeSuggestionsInternal(shouldDelay, true /* forStartInput */);
        }

        public void postResetCaches(final boolean tryResumeSuggestions, final int remainingTries) {
            removeMessages(MSG_RESET_CACHES);
            sendMessage(obtainMessage(MSG_RESET_CACHES, tryResumeSuggestions ? 1 : 0,
                    remainingTries, null));
        }

        public void postWaitForDictionaryLoad() {
            sendMessageDelayed(obtainMessage(MSG_WAIT_FOR_DICTIONARY_LOAD),
                    DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS);
        }

        public void cancelWaitForDictionaryLoad() {
            removeMessages(MSG_WAIT_FOR_DICTIONARY_LOAD);
        }

        public boolean hasPendingWaitForDictionaryLoad() {
            return hasMessages(MSG_WAIT_FOR_DICTIONARY_LOAD);
        }

        public void cancelUpdateSuggestionStrip() {
            removeMessages(MSG_UPDATE_SUGGESTION_STRIP);
        }

        public boolean hasPendingUpdateSuggestions() {
            return hasMessages(MSG_UPDATE_SUGGESTION_STRIP);
        }

        public boolean hasPendingReopenDictionaries() {
            return hasMessages(MSG_REOPEN_DICTIONARIES);
        }

        public void postUpdateShiftState() {
            removeMessages(MSG_UPDATE_SHIFT_STATE);
            sendMessageDelayed(obtainMessage(MSG_UPDATE_SHIFT_STATE),
                    mDelayInMillisecondsToUpdateShiftState);
        }

        public void postDeallocateMemory() {
            sendMessageDelayed(obtainMessage(MSG_DEALLOCATE_MEMORY),
                    DELAY_DEALLOCATE_MEMORY_MILLIS);
        }

        public void cancelDeallocateMemory() {
            removeMessages(MSG_DEALLOCATE_MEMORY);
        }

        public boolean hasPendingDeallocateMemory() {
            return hasMessages(MSG_DEALLOCATE_MEMORY);
        }

        @UsedForTesting
        public void removeAllMessages() {
            for (int i = 0; i <= MSG_LAST; ++i) {
                removeMessages(i);
            }
        }

        public void showGesturePreviewAndSuggestionStrip(final SuggestedWords suggestedWords,
                final boolean dismissGestureFloatingPreviewText) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP);
            final int arg1 = dismissGestureFloatingPreviewText
                    ? ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT
                    : ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT;
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP, arg1,
                    ARG2_UNUSED, suggestedWords).sendToTarget();
        }

        public void showSuggestionStrip(final SuggestedWords suggestedWords) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP);
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP,
                    ARG1_NOT_GESTURE_INPUT, ARG2_UNUSED, suggestedWords).sendToTarget();
        }

        public void showTailBatchInputResult(final SuggestedWords suggestedWords) {
            obtainMessage(MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED, suggestedWords).sendToTarget();
        }

        public void postSwitchLanguage(final InputMethodSubtype subtype) {
            obtainMessage(MSG_SWITCH_LANGUAGE_AUTOMATICALLY, subtype).sendToTarget();
        }

        // Working variables for the following methods.
        private boolean mIsOrientationChanging;
        private boolean mPendingSuccessiveImsCallback;
        private boolean mHasPendingStartInput;
        private boolean mHasPendingFinishInputView;
        private boolean mHasPendingFinishInput;
        private EditorInfo mAppliedEditorInfo;

        public void startOrientationChanging() {
            removeMessages(MSG_PENDING_IMS_CALLBACK);
            resetPendingImsCallback();
            mIsOrientationChanging = true;
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            if (latinIme.isInputViewShown()) {
                latinIme.mKeyboardSwitcher.saveKeyboardState();
            }
        }

        private void resetPendingImsCallback() {
            mHasPendingFinishInputView = false;
            mHasPendingFinishInput = false;
            mHasPendingStartInput = false;
        }

        private void executePendingImsCallback(final LatinIME latinIme, final EditorInfo editorInfo,
                boolean restarting) {
            if (mHasPendingFinishInputView) {
                latinIme.onFinishInputViewInternal(mHasPendingFinishInput);
            }
            if (mHasPendingFinishInput) {
                latinIme.onFinishInputInternal();
            }
            if (mHasPendingStartInput) {
                latinIme.onStartInputInternal(editorInfo, restarting);
            }
            resetPendingImsCallback();
        }

        public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the second onStartInput after orientation changed.
                mHasPendingStartInput = true;
            } else {
                if (mIsOrientationChanging && restarting) {
                    // This is the first onStartInput after orientation changed.
                    mIsOrientationChanging = false;
                    mPendingSuccessiveImsCallback = true;
                }
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, editorInfo, restarting);
                    latinIme.onStartInputInternal(editorInfo, restarting);
                }
            }
        }

        public void onStartInputView(final EditorInfo editorInfo, final boolean restarting) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)
                    && KeyboardId.equivalentEditorInfoForKeyboard(editorInfo, mAppliedEditorInfo)) {
                // Typically this is the second onStartInputView after orientation changed.
                resetPendingImsCallback();
            } else {
                if (mPendingSuccessiveImsCallback) {
                    // This is the first onStartInputView after orientation changed.
                    mPendingSuccessiveImsCallback = false;
                    resetPendingImsCallback();
                    sendMessageDelayed(obtainMessage(MSG_PENDING_IMS_CALLBACK),
                            PENDING_IMS_CALLBACK_DURATION_MILLIS);
                }
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, editorInfo, restarting);
                    latinIme.onStartInputViewInternal(editorInfo, restarting);
                    mAppliedEditorInfo = editorInfo;
                }
                cancelDeallocateMemory();
            }
        }

        public void onFinishInputView(final boolean finishingInput) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the first onFinishInputView after orientation changed.
                mHasPendingFinishInputView = true;
            } else {
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    latinIme.onFinishInputViewInternal(finishingInput);
                    mAppliedEditorInfo = null;
                }
                if (!hasPendingDeallocateMemory()) {
                    postDeallocateMemory();
                }
            }
        }

        public void onFinishInput() {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the first onFinishInput after orientation changed.
                mHasPendingFinishInput = true;
            } else {
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, null, false);
                    latinIme.onFinishInputInternal();
                }
            }
        }
    }

    static final class SubtypeState {
        private InputMethodSubtype mLastActiveSubtype;
        private boolean mCurrentSubtypeHasBeenUsed;

        public void setCurrentSubtypeHasBeenUsed() {
            mCurrentSubtypeHasBeenUsed = true;
        }

        public void switchSubtype(final IBinder token, final RichInputMethodManager richImm) {
            final InputMethodSubtype currentSubtype = richImm.getInputMethodManager()
                    .getCurrentInputMethodSubtype();
            final InputMethodSubtype lastActiveSubtype = mLastActiveSubtype;
            final boolean currentSubtypeHasBeenUsed = mCurrentSubtypeHasBeenUsed;
            if (currentSubtypeHasBeenUsed) {
                mLastActiveSubtype = currentSubtype;
                mCurrentSubtypeHasBeenUsed = false;
            }
            if (currentSubtypeHasBeenUsed
                    && richImm.checkIfSubtypeBelongsToThisImeAndEnabled(lastActiveSubtype)
                    && !currentSubtype.equals(lastActiveSubtype)) {
                richImm.setInputMethodAndSubtype(token, lastActiveSubtype);
                return;
            }
            richImm.switchToNextInputMethod(token, true /* onlyCurrentIme */);
        }
    }

    // Loading the native library eagerly to avoid unexpected UnsatisfiedLinkError at the initial
    // JNI call as much as possible.
    static {
        JniUtils.loadNativeLibrary();
    }

    public LatinIME() {
        super();
        mSettings = Settings.getInstance();
        mKeyboardSwitcher = KeyboardSwitcher.getInstance();
        mStatsUtilsManager = StatsUtilsManager.getInstance();
        mIsHardwareAcceleratedDrawingEnabled =
                InputMethodServiceCompatUtils.enableHardwareAcceleration(this);
        Log.i(TAG, "Hardware accelerated drawing: " + mIsHardwareAcceleratedDrawingEnabled);
    }

    @Override
    public void onCreate() {
        mDictation = new dev.flowtype.ime.Dictation(this, mDictationHost);
        mClipboard.start();
        Settings.init(this);
        DebugFlags.init(dev.flowtype.ime.FlowPrefs.get(this)); // FlowType: Direct Boot
        RichInputMethodManager.init(this);
        mRichImm = RichInputMethodManager.getInstance();
        AudioAndHapticFeedbackManager.init(this);
        AccessibilityUtils.init(this);
        mStatsUtilsManager.onCreate(this /* context */, mDictionaryFacilitator);
        final WindowManager wm = getSystemService(WindowManager.class);
        mDisplayContext = getDisplayContext();
        KeyboardSwitcher.init(this);
        super.onCreate();

        mHandler.onCreate();

        // TODO: Resolve mutual dependencies of {@link #loadSettings()} and
        // {@link #resetDictionaryFacilitatorIfNecessary()}.
        loadSettings();
        resetDictionaryFacilitatorIfNecessary();

        // Register to receive ringer mode change.
        final IntentFilter filter = new IntentFilter();
        filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        registerReceiver(mRingerModeChangeReceiver, filter);

        // FlowType: no dictionary pack, so no receivers for its installs and new dictionaries.

        final IntentFilter dictDumpFilter = new IntentFilter();
        dictDumpFilter.addAction(DictionaryDumpBroadcastReceiver.DICTIONARY_DUMP_INTENT_ACTION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mDictionaryDumpBroadcastReceiver, dictDumpFilter,
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mDictionaryDumpBroadcastReceiver, dictDumpFilter);
        }

        final IntentFilter hideSoftInputFilter = new IntentFilter();
        hideSoftInputFilter.addAction(ACTION_HIDE_SOFT_INPUT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mHideSoftInputReceiver, hideSoftInputFilter,
                    PERMISSION_HIDE_SOFT_INPUT, null /* scheduler */, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(mHideSoftInputReceiver, hideSoftInputFilter,
                    PERMISSION_HIDE_SOFT_INPUT, null /* scheduler */);
        }

        // FlowType: started before the first unlock (Direct Boot), the keyboard runs on default
        // settings and the base dictionary; at unlock it switches to the user's.
        if (!dev.flowtype.ime.FlowPrefs.isUnlocked(this)) {
            registerReceiver(mUserUnlockedReceiver, new IntentFilter(Intent.ACTION_USER_UNLOCKED));
            mUnlockReceiverRegistered = true;
        }

        StatsUtils.onCreate(mSettings.getCurrent(), mRichImm);
    }

    // Has to be package-visible for unit tests
    @UsedForTesting
    void loadSettings() {
        final Locale locale = mRichImm.getCurrentSubtypeLocale();
        final EditorInfo editorInfo = getCurrentInputEditorInfo();
        final InputAttributes inputAttributes = new InputAttributes(
                editorInfo, isFullscreenMode(), getPackageName(),
                // Futhok: autocorrect the user turned on where the app asks for none.
                dev.flowtype.ime.FieldCorrection.isOn(dev.flowtype.ime.FlowPrefs.get(this),
                        editorInfo, getPackageName()));
        mSettings.loadSettings(this, locale, inputAttributes);
        final SettingsValues currentSettingsValues = mSettings.getCurrent();
        AudioAndHapticFeedbackManager.getInstance().onSettingsChanged(currentSettingsValues);
        // This method is called on startup and language switch, before the new layout has
        // been displayed. Opening dictionaries never affects responsivity as dictionaries are
        // asynchronously loaded.
        if (!mHandler.hasPendingReopenDictionaries()) {
            resetDictionaryFacilitator(locale);
        }
        refreshPersonalizationDictionarySession(currentSettingsValues);
        resetDictionaryFacilitatorIfNecessary();
        mStatsUtilsManager.onLoadSettings(this /* context */, currentSettingsValues);
    }

    private void refreshPersonalizationDictionarySession(
            final SettingsValues currentSettingsValues) {
        if (!currentSettingsValues.mUsePersonalizedDicts) {
            // Remove user history dictionaries.
            PersonalizationHelper.removeAllUserHistoryDictionaries(this);
            mDictionaryFacilitator.clearUserHistoryDictionary(this);
        }
    }

    // Note that this method is called from a non-UI thread.
    @Override
    public void onUpdateMainDictionaryAvailability(final boolean isMainDictionaryAvailable) {
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.setMainDictionaryAvailability(isMainDictionaryAvailable);
        }
        if (mHandler.hasPendingWaitForDictionaryLoad()) {
            mHandler.cancelWaitForDictionaryLoad();
            mHandler.postResumeSuggestions(false /* shouldDelay */);
        }
    }

    void resetDictionaryFacilitatorIfNecessary() {
        final Locale subtypeSwitcherLocale = mRichImm.getCurrentSubtypeLocale();
        final Locale subtypeLocale;
        if (subtypeSwitcherLocale == null) {
            // This happens in very rare corner cases - for example, immediately after a switch
            // to LatinIME has been requested, about a frame later another switch happens. In this
            // case, we are about to go down but we still don't know it, however the system tells
            // us there is no current subtype.
            Log.e(TAG, "System is reporting no current subtype.");
            subtypeLocale = getResources().getConfiguration().locale;
        } else {
            subtypeLocale = subtypeSwitcherLocale;
        }
        if (mDictionaryFacilitator.isForLocale(subtypeLocale)
                && mDictionaryFacilitator.isForAccount(mSettings.getCurrent().mAccount)) {
            return;
        }
        resetDictionaryFacilitator(subtypeLocale);
    }

    /**
     * Reset the facilitator by loading dictionaries for the given locale and
     * the current settings values.
     *
     * @param locale the locale
     */
    // TODO: make sure the current settings always have the right locales, and read from them.
    private void resetDictionaryFacilitator(final Locale locale) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        mDictionaryFacilitator.resetDictionaries(this /* context */, locale,
                settingsValues.mUseContactsDict, settingsValues.mUsePersonalizedDicts,
                false /* forceReloadMainDictionary */,
                settingsValues.mAccount, "" /* dictNamePrefix */,
                this /* DictionaryInitializationListener */);
        if (settingsValues.mAutoCorrectionEnabledPerUserSettings) {
            mInputLogic.mSuggest.setAutoCorrectionThreshold(
                    settingsValues.mAutoCorrectionThreshold);
        }
        mInputLogic.mSuggest.setPlausibilityThreshold(settingsValues.mPlausibilityThreshold);
    }

    /**
     * Reset suggest by loading the main dictionary of the current locale.
     */
    /* package private */ void resetSuggestMainDict() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        mDictionaryFacilitator.resetDictionaries(this /* context */,
                mDictionaryFacilitator.getLocale(), settingsValues.mUseContactsDict,
                settingsValues.mUsePersonalizedDicts,
                true /* forceReloadMainDictionary */,
                settingsValues.mAccount, "" /* dictNamePrefix */,
                this /* DictionaryInitializationListener */);
    }

    @Override
    public void onDestroy() {
        mDictation.onDestroy();
        mClipboard.stop();
        mDictionaryFacilitator.closeDictionaries();
        mSettings.onDestroy();
        if (mUnlockReceiverRegistered) {
            unregisterReceiver(mUserUnlockedReceiver);
            mUnlockReceiverRegistered = false;
        }
        unregisterReceiver(mHideSoftInputReceiver);
        unregisterReceiver(mRingerModeChangeReceiver);
        unregisterReceiver(mDictionaryDumpBroadcastReceiver);
        mStatsUtilsManager.onDestroy(this /* context */);
        super.onDestroy();
    }

    // FlowType: see onCreate.
    private boolean mUnlockReceiverRegistered;
    private final BroadcastReceiver mUserUnlockedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            onUserUnlocked();
        }
    };

    /** FlowType: switch from the before-unlock defaults to the user's settings and dictionaries. */
    void onUserUnlocked() {
        if (mUnlockReceiverRegistered) {
            unregisterReceiver(mUserUnlockedReceiver);
            mUnlockReceiverRegistered = false;
        }
        mSettings.onUserUnlocked();
        mClipboard.start();
        dev.flowtype.ime.TapTargets.reload();
        // loadSettings reopens the dictionaries, now with the personal dictionary and learned
        // words; the keyboard view is rebuilt in the user's style.
        loadSettings();
        mKeyboardSwitcher.recreateInputView(mDisplayContext);
        final EditorInfo editorInfo = getCurrentInputEditorInfo();
        if (editorInfo != null && isInputViewShown()) {
            mKeyboardSwitcher.loadKeyboard(editorInfo, mSettings.getCurrent(),
                    getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        }
    }

    @UsedForTesting
    public void recycle() {
        unregisterReceiver(mDictionaryDumpBroadcastReceiver);
        unregisterReceiver(mRingerModeChangeReceiver);
        mInputLogic.recycle();
    }

    private boolean isImeSuppressedByHardwareKeyboard() {
        final KeyboardSwitcher switcher = KeyboardSwitcher.getInstance();
        return !onEvaluateInputViewShown() && switcher.isImeSuppressedByHardwareKeyboard(
                mSettings.getCurrent(), switcher.getKeyboardSwitchState());
    }

    @Override
    public void onConfigurationChanged(final Configuration conf) {
        mConfigurationChangedAt = android.os.SystemClock.uptimeMillis(); // FlowType
        SettingsValues settingsValues = mSettings.getCurrent();
        if (settingsValues.mDisplayOrientation != conf.orientation) {
            mHandler.startOrientationChanging();
            mInputLogic.onOrientationChange(mSettings.getCurrent());
        }
        if (settingsValues.mHasHardwareKeyboard != Settings.readHasHardwareKeyboard(conf)) {
            // If the state of having a hardware keyboard changed, then we want to reload the
            // settings to adjust for that.
            // TODO: we should probably do this unconditionally here, rather than only when we
            // have a change in hardware keyboard configuration.
            loadSettings();
            settingsValues = mSettings.getCurrent();
            if (isImeSuppressedByHardwareKeyboard()) {
                // We call cleanupInternalStateForFinishInput() because it's the right thing to do;
                // however, it seems at the moment the framework is passing us a seemingly valid
                // but actually non-functional InputConnection object. So if this bug ever gets
                // fixed we'll be able to remove the composition, but until it is this code is
                // actually not doing much.
                cleanupInternalStateForFinishInput();
            }
        }
        super.onConfigurationChanged(conf);
    }

    @Override
    public void onInitializeInterface() {
        mDisplayContext = getDisplayContext();
        mKeyboardSwitcher.updateKeyboardTheme(mDisplayContext);
    }

    /**
     * Returns the context object whose resources are adjusted to match the metrics of the display.
     *
     * Note that before {@link android.os.Build.VERSION_CODES#KITKAT}, there is no way to support
     * multi-display scenarios, so the context object will just return the IME context itself.
     *
     * With initiating multi-display APIs from {@link android.os.Build.VERSION_CODES#KITKAT}, the
     * context object has to return with re-creating the display context according the metrics
     * of the display in runtime.
     *
     * Starts from {@link android.os.Build.VERSION_CODES#S_V2}, the returning context object has
     * became to IME context self since it ends up capable of updating its resources internally.
     *
     * @see android.content.Context#createDisplayContext(Display)
     */
    private @NonNull Context getDisplayContext() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
            // createDisplayContext is not available.
            return this;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            // IME context sources is now managed by WindowProviderService from Android 12L.
            return this;
        }
        // An issue in Q that non-activity components Resources / DisplayMetrics in
        // Context doesn't well updated when the IME window moving to external display.
        // Currently we do a workaround is to create new display context directly and re-init
        // keyboard layout with this context.
        final WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        return createDisplayContext(wm.getDefaultDisplay());
    }

    @Override
    public View onCreateInputView() {
        StatsUtils.onCreateInputView();
        return mKeyboardSwitcher.onCreateInputView(mDisplayContext,
                mIsHardwareAcceleratedDrawingEnabled);
    }

    @Override
    public void setInputView(final View view) {
        super.setInputView(view);
        mInputView = view;
        // FlowType: Android 15+ draws keyboards under the navigation bar, so leave room for it.
        // A transparent or hidden bar can report zero height while its gesture area still takes
        // taps, so use whichever is larger.
        // The input view spans the whole window, so its themed background (if any) only fills
        // that padding, keeping the app above visible.
        mNavBarFill = view.getBackground();
        view.setBackground(null);
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            mBottomInset = insets.getInsets(android.view.WindowInsets.Type.navigationBars()
                    | android.view.WindowInsets.Type.mandatorySystemGestures()).bottom;
            applyPlacement();
            return insets;
        });
        // Android only announces the insets when they change. A view made while the window is up,
        // as when the theme or font size changes behind the lock screen, would never hear of them
        // and sit under the navigation bar: it has to ask.
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(final View v) {
                v.requestApplyInsets();
            }

            @Override
            public void onViewDetachedFromWindow(final View v) {}
        });
        if (view.isAttachedToWindow()) view.requestApplyInsets();
        // Until the answer, the insets the last view had.
        if (mBottomInset > 0) applyPlacement();
        // FlowType: the placement editor covers the input view while it is open.
        mPlacementEditor = new dev.flowtype.ime.PlacementEditorView(view.getContext(),
                mPlacementHost);
        mPlacementEditor.setVisibility(View.GONE);
        ((android.view.ViewGroup) view).addView(mPlacementEditor,
                new android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        view.findViewById(R.id.main_keyboard_frame).addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> {
                    updateKeyboardBackgroundBand();
                    if (mPlacementEditor.getVisibility() == View.VISIBLE) mPlacementEditor.sync();
                });
        mTranslatorBar = view.findViewById(R.id.translator_bar);
        mTranslatorBar.setListener(mTranslatorListener);
        if (isTranslatorOpen()) { // the view was made anew, as on a fold
            mTranslatorBar.open(mTranslatorBox, mTranslatorLanguages);
            mTranslatorBar.setTyping(isTranslating());
            mTranslations.again();
            openSpeaker();
        }
        mEmojiSearch = view.findViewById(R.id.emoji_search_bar);
        mEmojiSearch.setListener(mEmojiSearchListener);
        mInsetsUpdater = ViewOutlineProviderCompatUtils.setInsetsOutlineProvider(view);
        updateSoftInputWindowLayoutParameters();
        mSuggestionStripView = (SuggestionStripView)view.findViewById(R.id.suggestion_strip_view);
        if (hasSuggestionStripView()) {
            mSuggestionStripView.setListener(this, view);
            final MainKeyboardView keys = mKeyboardSwitcher.getMainKeyboardView();
            if (keys != null) keys.setFlowMicKey(mMicKeyAmongTheKeys);
            if (mDictation != null && mDictation.inVoiceMode()) {
                mSuggestionStripView.setVoiceMode(true);
                mSuggestionStripView.setVoiceState(mDictation.state(), 0f);
            }
        }
    }

    // FlowType: keyboard size and position (dev.flowtype.ime.KeyboardPlacement), and the editor
    // that sets them from the suggestion strip.
    private int mBottomInset;
    private android.graphics.drawable.Drawable mNavBarFill;
    private dev.flowtype.ime.PlacementEditorView mPlacementEditor;

    private Context placementContext() {
        return mDisplayContext != null ? mDisplayContext : this;
    }

    private int screenHeight() {
        return placementContext().getSystemService(android.view.WindowManager.class)
                .getCurrentWindowMetrics().getBounds().height();
    }

    private int stripHeight() {
        return hasSuggestionStripView() && mSuggestionStripView.getVisibility() != View.GONE
                ? mSuggestionStripView.getHeight() : 0;
    }

    /** Positions the keyboard: its width and left edge, and the gap below it. */
    private void applyPlacement() {
        if (mInputView == null) return;
        final Context context = placementContext();
        final dev.flowtype.ime.KeyboardPlacement placement =
                dev.flowtype.ime.KeyboardPlacement.load(context);
        final int available = com.android.inputmethod.latin.utils.ResourceUtils.getDefaultKeyboardWidth(context);
        for (final int id : new int[] { R.id.main_keyboard_frame, R.id.emoji_palettes_view,
                R.id.clipboard_panel }) {
            final View child = mInputView.findViewById(id);
            if (child == null) continue;
            final android.widget.FrameLayout.LayoutParams lp =
                    (android.widget.FrameLayout.LayoutParams) child.getLayoutParams();
            lp.width = placement.widthPx(available);
            lp.leftMargin = placement.leftPx(available);
            lp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.LEFT;
            child.setLayoutParams(lp);
        }
        final View frame = mInputView.findViewById(R.id.main_keyboard_frame);
        final int lift = placement.liftPx(screenHeight(), mBottomInset, frame.getHeight());
        mInputView.setPadding(mInputView.getPaddingLeft(), mInputView.getPaddingTop(),
                mInputView.getPaddingRight(), mBottomInset + lift);
        updateKeyboardBackgroundBand();
    }

    /**
     * The input view spans the whole window, so its themed background only fills a band at the
     * bottom: the keyboard's height plus the gap below it, keeping the app above visible.
     */
    private void updateKeyboardBackgroundBand() {
        if (mInputView == null || mNavBarFill == null) return;
        // A panel takes the keyboard's place; a hidden view keeps its last height.
        final View frame = mKeyboardSwitcher.isShowingPanel()
                ? mKeyboardSwitcher.getVisibleKeyboardView()
                : mInputView.findViewById(R.id.main_keyboard_frame);
        final int height = mInputView.getPaddingBottom() + frame.getHeight();
        if (height <= 0) {
            mInputView.setBackground(null);
            return;
        }
        final android.graphics.drawable.LayerDrawable band =
                new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[] { mNavBarFill });
        band.setLayerGravity(0, android.view.Gravity.BOTTOM
                | android.view.Gravity.FILL_HORIZONTAL);
        band.setLayerHeight(0, height);
        // The bar above the keys, with the line on top of it, goes on to the edges of the screen
        // beside a keyboard that is narrower.
        final View bar = visibleBar();
        if (bar != null) {
            final int layer = band.addLayer(bar.getBackground().getConstantState().newDrawable(
                    getResources(), bar.getContext().getTheme()));
            band.setLayerGravity(layer, android.view.Gravity.BOTTOM
                    | android.view.Gravity.FILL_HORIZONTAL);
            band.setLayerHeight(layer, bar.getHeight());
            band.setLayerInsetBottom(layer, height - bar.getHeight());
        }
        mInputView.setBackground(band);
    }

    /** The bar on top of the keys or of the emoji panel, or null while there is none. */
    private View visibleBar() {
        final View[] bars = mKeyboardSwitcher.isShowingPanel()
                ? new View[] { mKeyboardSwitcher.getVisibleKeyboardView()
                        .findViewById(R.id.emoji_search_row) }
                : new View[] { mTranslatorBar, mEmojiSearch, mSuggestionStripView };
        for (final View bar : bars) {
            if (bar != null && bar.getVisibility() != View.GONE && bar.getHeight() > 0
                    && bar.getBackground() != null) {
                return bar;
            }
        }
        return null;
    }

    /** The empty space above the first row of keys, for the suggestion strip. */
    public void onKeyboardGap(final int gap) {
        if (mSuggestionStripView != null) mSuggestionStripView.setGapBelow(gap);
    }

    /** FlowType: a keyboard was put on screen; the bar's keys follow the letters' layout. */
    public void onFlowKeyboard(final Keyboard keyboard) {
        if (mSuggestionStripView != null) mSuggestionStripView.setBarKeyboard(keyboard);
    }

    /**
     * FlowType: which of the bar's buttons there are now (dev.flowtype.ime.BarKeys). The user may
     * have put them among the keys, so after a change the keyboards are built again.
     */
    private void updateOfferedKeys() {
        if (!dev.flowtype.ime.BarKeys.setOffered(mClipboardOffered, mTranslatorOffered,
                mSettings.getCurrent().mShowsVoiceInputKey)) {
            return;
        }
        // Only keyboards that hold such a button differ; most people leave them in the bar.
        if (!dev.flowtype.ime.KeyWidths.anyGuests(placementContext())) return;
        com.android.inputmethod.keyboard.KeyboardLayoutSet.onKeyboardThemeChanged();
        if (mInputView != null) {
            mInputView.post(() -> {
                if (mKeyboardSwitcher.getMainKeyboardView() != null) loadKeyboard();
            });
        }
    }

    // FlowType: a key of the keyboard that the user put in the bar acts as it does down there.
    @Override
    public void onBarKeyDown(final int code, final int repeat) {
        onPressKey(code, repeat, true /* isSinglePointer */);
    }

    @Override
    public void onBarKeyType(final int code, final String text, final boolean isRepeat) {
        if (text != null) {
            onTextInput(text);
        } else {
            onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, isRepeat);
        }
    }

    @Override
    public void onBarKeyUp(final int code) {
        onReleaseKey(code, false /* withSliding */);
    }

    /** FlowType: the Globe key shows the system's list of keyboards. */
    public void showKeyboardPicker() {
        mRichImm.getInputMethodManager().showInputMethodPicker();
    }

    /**
     * Samsung runs a keyboard's window at 60 Hz, which shows when the emoji list scrolls. While a panel
     * is open, this asks for the display's fastest rate; the user's and the battery's limits still hold.
     */
    private void updateRefreshRate() {
        final android.view.Window window = getWindow().getWindow();
        if (window == null) return;
        float rate = 0; // the system's choice
        if (mKeyboardSwitcher.isShowingPanelView()) {
            final android.view.Display display = window.getDecorView().getDisplay();
            if (display != null) rate = dev.flowtype.ime.Refresh.fastest(display);
        }
        final android.view.WindowManager.LayoutParams attributes = window.getAttributes();
        if (attributes.preferredRefreshRate == rate) return;
        attributes.preferredRefreshRate = rate;
        window.setAttributes(attributes);
    }

    /** The keys and the emoji panel took each other's place. */
    public void onKeyboardFrameChanged() {
        updateRefreshRate();
        if (mInputView != null) mInputView.post(this::updateKeyboardBackgroundBand);
    }

    // FlowType: emoji search (dev.flowtype.ime.EmojiSearchBar). While it is open the keys type into
    // its box, not into the app, and swiping words is off.
    private dev.flowtype.ime.EmojiSearchBar mEmojiSearch;
    private String mEmojiSearchField;

    private boolean isSearchingEmoji() {
        return mEmojiSearch != null && mEmojiSearch.isOpen();
    }

    /** Whether the emoji used here may be kept: not in password and private fields. */
    public boolean mayRememberEmoji() {
        return !mSettings.getCurrent().mInputAttributes.mNoLearning;
    }

    public void openEmojiSearch() {
        if (mEmojiSearch == null || !hasSuggestionStripView()) return;
        final int box = mKeyboardSwitcher.emojiSearchBoxWidth();
        // Back to the letters, as the panel's ABC key does.
        onCodeInput(Constants.CODE_ALPHA_FROM_EMOJI, Constants.NOT_A_COORDINATE,
                Constants.NOT_A_COORDINATE, false /* isKeyRepeat */);
        mEmojiSearchField = dictationField(getCurrentInputEditorInfo());
        mSuggestionStripView.setReplaced(true);
        mEmojiSearch.open(mayRememberEmoji(), box);
        final MainKeyboardView keys = mKeyboardSwitcher.getMainKeyboardView();
        keys.setGestureHandlingEnabledByUser(false, false, false);
        mKeyboardSwitcher.requestUpdatingShiftState(Constants.TextUtils.CAP_MODE_OFF,
                com.android.inputmethod.latin.utils.RecapitalizeStatus.NOT_A_RECAPITALIZE_MODE);
    }

    private void closeEmojiSearch() {
        if (!isSearchingEmoji()) return;
        mEmojiSearch.close();
        mSuggestionStripView.setReplaced(false);
        setNeutralSuggestionStrip();
        final SettingsValues settings = mSettings.getCurrent();
        mKeyboardSwitcher.getMainKeyboardView().setGestureHandlingEnabledByUser(
                settings.mGestureInputEnabled, settings.mGestureTrailEnabled,
                settings.mGestureFloatingPreviewTextEnabled);
        mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                getCurrentRecapitalizeState());
    }

    private final dev.flowtype.ime.EmojiSearchBar.Listener mEmojiSearchListener =
            new dev.flowtype.ime.EmojiSearchBar.Listener() {
        @Override
        public void onEmojiChosen(final String emoji) {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    Constants.CODE_UNSPECIFIED, mEmojiSearch);
            commitText(emoji);
        }

        @Override
        public void onSearchLeft() {
            onCodeInput(Constants.CODE_EMOJI, Constants.NOT_A_COORDINATE,
                    Constants.NOT_A_COORDINATE, false /* isKeyRepeat */);
        }
    };

    /** A key while searching. Returns false for keys that work as usual, such as shift. */
    private boolean typeIntoEmojiSearch(final Event event) {
        if (event.mKeyCode == Constants.CODE_EMOJI) {
            closeEmojiSearch();
            return false; // and on to the panel
        }
        if (leavesTextAlone(event.mKeyCode)) return false;
        if (event.mKeyCode == Constants.CODE_DELETE) {
            mEmojiSearch.deleteLast();
        } else if (event.mCodePoint == Constants.CODE_ENTER) {
            mEmojiSearch.chooseFirst();
        } else if (event.mCodePoint >= Constants.CODE_SPACE) {
            mEmojiSearch.type(new String(Character.toChars(event.mCodePoint)));
        }
        mKeyboardSwitcher.onEvent(event, Constants.TextUtils.CAP_MODE_OFF,
                com.android.inputmethod.latin.utils.RecapitalizeStatus.NOT_A_RECAPITALIZE_MODE);
        return true;
    }

    // FlowType: the translator (dev.flowtype.ime.TranslatorBar, docs/phases/phase-8.md). While it is
    // open, everything here edits its box as if that were the app's field: these two methods are the
    // only way LatinIME reaches a field. The app's own field is left alone until Insert, or until
    // the user taps it: a tap in either one moves the typing there.
    private dev.flowtype.ime.TranslatorBar mTranslatorBar;
    private dev.flowtype.ime.TranslatorBox mTranslatorBox; // null while closed
    private EditorInfo mTranslatorBoxInfo;
    private dev.flowtype.ime.TranslatorLanguages mTranslatorLanguages;
    /** Whether the app's field gets the button; set as input starts there. */
    private boolean mTranslatorOffered;
    /** The app's field below it. */
    private String mTranslatorField;
    /** The keyboard went away with the translator open: kept for a moment, in case of a fold. */
    private boolean mTranslatorWaits;
    /** The translator is open, but the user went back to typing in the app. */
    private boolean mTypingInApp;
    /** When this keyboard last changed the app's field, which moves the cursor there without a tap. */
    private long mAppEditedAt;
    private long mConfigurationChangedAt = -TRANSLATOR_FOLD_MS;
    private static final long TRANSLATOR_FOLD_MS = 10_000;
    /** The cursor in the app's field, which moves on while the box is edited. */
    private int mAppSelStart = -1;
    private int mAppSelEnd = -1;

    /** Whether the translator is open and its box is what is being typed in. */
    private boolean isTranslating() {
        return isTranslatorOpen() && !mTypingInApp;
    }

    private boolean isFolding() {
        return android.os.SystemClock.uptimeMillis() - mConfigurationChangedAt < TRANSLATOR_FOLD_MS;
    }

    @Override
    public android.view.inputmethod.InputConnection getCurrentInputConnection() {
        return isTranslating() ? mTranslatorBox : super.getCurrentInputConnection();
    }

    @Override
    public EditorInfo getCurrentInputEditorInfo() {
        return isTranslating() ? mTranslatorBoxInfo : super.getCurrentInputEditorInfo();
    }

    private final dev.flowtype.ime.TranslatorRequests mTranslations =
            new dev.flowtype.ime.TranslatorRequests(
                    new dev.flowtype.ime.TranslatorRequests.Service() {
        private dev.flowtype.voice.client.TranslatorClient mClient;

        private dev.flowtype.voice.client.TranslatorClient client() {
            if (mClient == null) {
                mClient = new dev.flowtype.voice.client.TranslatorClient(LatinIME.this,
                        LatinIME.this::onNoTranslator,
                        (text, outcome) -> mTranslations.onAnswer(text, outcome));
            }
            return mClient;
        }

        @Override
        public void warm() {
            client().warm();
        }

        @Override
        public void translate(final String text, final String from, final String to) {
            client().translate(text, from, to);
        }

        @Override
        public void cancel() {
            client().cancel();
        }

        @Override
        public void disconnect() {
            if (mClient != null) mClient.disconnect();
        }
    }, new dev.flowtype.ime.TranslatorRequests.Listener() {
        @Override
        public void onWaiting() {
            mTranslatorBar.showWaiting();
        }

        @Override
        public void onNothing() {
            mTranslatorBar.showNothing();
        }

        @Override
        public void onTranslated(final String text,
                final dev.flowtype.voice.client.VoiceProtocol.Translation outcome) {
            mTranslatorBar.showTranslation(text, outcome);
        }
    }, (delayMs, action) -> {
        mHandler.postDelayed(action, delayMs);
        return () -> mHandler.removeCallbacks(action);
    });

    private dev.flowtype.ime.TranslatorSpeaker mSpeaker; // made when the translator first opens

    /** Asks the phone's text-to-speech app for its voices. It gets a text only after a tap. */
    private void openSpeaker() {
        if (mSpeaker == null) {
            final dev.flowtype.ime.PhoneSpeech phone = new dev.flowtype.ime.PhoneSpeech(this);
            mSpeaker = new dev.flowtype.ime.TranslatorSpeaker(phone,
                    new dev.flowtype.ime.TranslatorSpeaker.Listener() {
                @Override
                public void onSpeakers(final dev.flowtype.ime.TranslatorSpeaker.State left,
                        final dev.flowtype.ime.TranslatorSpeaker.State right) {
                    mTranslatorBar.setSpeakers(left, right);
                }

                @Override
                public void onNoVoice(final String language) {
                    android.widget.Toast.makeText(LatinIME.this,
                            getString(phone.openDownloads()
                                    ? R.string.flow_translator_get_voice
                                    : R.string.flow_translator_no_voice, getString(
                                    dev.flowtype.ime.TranslatorLanguages.name(language))),
                            android.widget.Toast.LENGTH_LONG).show();
                }

                @Override
                public void onSpeakingFailed() {
                    android.widget.Toast.makeText(LatinIME.this,
                            R.string.flow_translator_speak_failed,
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            }, java.util.Locale.getDefault().getCountry());
        }
        mSpeaker.open(mTranslatorLanguages.from, mTranslatorLanguages.to);
    }

    @Override
    public boolean offersTranslator() {
        return mTranslatorOffered;
    }

    @Override
    public boolean isTranslatorOpen() {
        return mTranslatorBox != null && !mTranslatorWaits;
    }

    @Override
    public void toggleTranslator() {
        if (!isTranslatorOpen()) {
            openTranslator();
            return;
        }
        mTranslatorBar.say(R.string.flow_translator_said_closed);
        closeTranslator();
    }

    /** Lite, or no voice models at all: to the page that has them. */
    private void onNoTranslator() {
        if (!isTranslatorOpen()) return;
        closeTranslator();
        android.widget.Toast.makeText(this, R.string.flow_translator_no_model,
                android.widget.Toast.LENGTH_LONG).show();
        startActivity(new Intent().setClassName(this, dev.flowtype.ime.FlowSettings.ACTIVITY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(dev.flowtype.ime.Dictation.EXTRA_OPEN_VOICE_PAGE, true));
    }

    public void openTranslator() {
        final EditorInfo app = super.getCurrentInputEditorInfo();
        if (mTranslatorBox != null || mTranslatorBar == null || app == null || isInPrivateField()
                || !dev.flowtype.ime.TranslatorBar.fits(app)) {
            return;
        }
        closeEmojiSearch();
        if (mDictation != null) mDictation.interrupt();
        mInputLogic.finishInput(); // the word being typed in the app stays as it is
        mTranslatorField = dictationField(app);
        mTranslatorLanguages = dev.flowtype.ime.TranslatorLanguages.load(
                dev.flowtype.ime.FlowPrefs.get(this));
        mTranslatorBoxInfo = dev.flowtype.ime.TranslatorBar.boxInfo(app, getPackageName(),
                mTranslatorLanguages.typesEnglish());
        mTranslatorBox = new dev.flowtype.ime.TranslatorBox(this::onTranslatorBoxChanged);
        mAppEditedAt = android.os.SystemClock.uptimeMillis(); // it may still report the last word
        mTranslatorBar.open(mTranslatorBox, mTranslatorLanguages);
        mTranslations.open(mTranslatorLanguages.from, mTranslatorLanguages.to);
        openSpeaker();
        startInTranslatorBox(false /* restarting */);
    }

    /** Typing goes to the app's field, with the translator still open. */
    private void typeInApp() {
        final EditorInfo app = super.getCurrentInputEditorInfo();
        if (!isTranslating() || app == null) return;
        if (mDictation != null) mDictation.interrupt(); // while its text is still in reach
        mInputLogic.finishInput();
        mTypingInApp = true;
        mTranslatorBar.setTyping(false);
        mTranslatorBar.sayTyping(false);
        startInApp(app, false /* restarting */);
    }

    /** Typing goes to the translator's box again. */
    private void typeInTranslator() {
        if (!isTranslatorOpen() || !mTypingInApp) return;
        if (mDictation != null) mDictation.interrupt();
        mInputLogic.finishInput();
        mTypingInApp = false;
        mAppEditedAt = android.os.SystemClock.uptimeMillis();
        mTranslatorBar.setTyping(true);
        startInTranslatorBox(false /* restarting */);
    }

    private void startInApp(final EditorInfo app, final boolean restarting) {
        app.initialSelStart = mAppSelStart;
        app.initialSelEnd = mAppSelEnd;
        onStartInputViewInternal(app, restarting);
    }

    /** The user tapped the app's field. Not every app says so: see onUpdateSelection too. */
    @Override
    @SuppressWarnings("deprecation")
    public void onViewClicked(final boolean focusChanged) {
        super.onViewClicked(focusChanged);
        typeInApp();
    }

    /** Whether the cursor in the app's field moved because the user tapped there. */
    private boolean isTapInApp() {
        final android.view.inputmethod.InputConnection app = super.getCurrentInputConnection();
        if (app == null || !isInputViewShown() || isFolding()) return false;
        final boolean empty = android.text.TextUtils.isEmpty(app.getTextBeforeCursor(1, 0))
                && android.text.TextUtils.isEmpty(app.getTextAfterCursor(1, 0))
                && android.text.TextUtils.isEmpty(app.getSelectedText(0));
        return dev.flowtype.ime.TranslatorBar.isTapInApp(
                android.os.SystemClock.uptimeMillis() - mAppEditedAt, empty);
    }

    private void startInTranslatorBox(final boolean restarting) {
        mTranslatorBoxInfo.initialSelStart = mTranslatorBox.selectionStart();
        mTranslatorBoxInfo.initialSelEnd = mTranslatorBox.selectionEnd();
        onStartInputViewInternal(mTranslatorBoxInfo, restarting);
    }

    /** Back to the app's field, where the cursor may have moved since. */
    private void closeTranslator() {
        if (!isTranslatorOpen()) return;
        if (isTranslating() && mDictation != null) mDictation.interrupt();
        mInputLogic.finishInput();
        forgetTranslator();
        final EditorInfo app = getCurrentInputEditorInfo();
        if (app != null) startInApp(app, false /* restarting */);
    }

    private void forgetTranslator() {
        mHandler.removeCallbacks(mForgetTranslator);
        mTranslatorBox = null;
        mTranslatorBoxInfo = null;
        mTranslatorField = null;
        mTranslatorWaits = false;
        mTypingInApp = false;
        mTranslations.close();
        if (mSpeaker != null) mSpeaker.close();
        if (mTranslatorBar != null) mTranslatorBar.close();
    }

    private final Runnable mForgetTranslator = this::forgetTranslator;

    /**
     * Input starts in the app while the translator is or was open. Returns whether the box goes on
     * instead: when the app only restarted its field, or after a fold. If the user was typing in the
     * app, that goes on, below the open translator.
     */
    private boolean keepTranslating(final EditorInfo app) {
        final boolean folded = isFolding();
        if (folded && app != null && app.inputType == InputType.TYPE_NULL) {
            // An app that rebuilds its screen for the fold is without a field for a moment.
            if (isTranslatorOpen()) {
                if (isTranslating()) mInputLogic.finishInput();
                setTranslatorWaiting();
            }
            return false;
        }
        final boolean sameField = app != null && dictationField(app).equals(mTranslatorField);
        if (!sameField || (mTranslatorWaits && !folded)) {
            if (isTranslating()) mInputLogic.finishInput();
            forgetTranslator();
            return false;
        }
        if (mTranslatorWaits) {
            mHandler.removeCallbacks(mForgetTranslator);
            mTranslatorWaits = false;
            mTranslatorBar.open(mTranslatorBox, mTranslatorLanguages);
            mTranslatorBar.setTyping(isTranslating());
            mTranslations.again();
            openSpeaker();
            if (isTranslating()) startInTranslatorBox(false /* restarting */);
        } else if (folded && isTranslating()) {
            startInTranslatorBox(false /* restarting */); // the keyboard itself changed size
        }
        return !mTypingInApp;
    }

    private void setTranslatorWaiting() {
        mTranslatorWaits = true;
        if (mSpeaker != null) mSpeaker.close();
        mTranslatorBar.close();
        mHandler.postDelayed(mForgetTranslator, TRANSLATOR_FOLD_MS);
    }

    private void onTranslatorBoxChanged(final dev.flowtype.ime.TranslatorBox box,
            final boolean textChanged, final int oldStart, final int oldEnd) {
        mTranslatorBar.refresh();
        if (textChanged) {
            mTranslations.onText(box.text());
            if (mSpeaker != null) mSpeaker.stop();
        }
        final int start = box.selectionStart();
        final int end = box.selectionEnd();
        if (start == oldStart && end == oldEnd) return;
        // Later, as an app's own report comes: LatinIME is in the middle of its edit.
        mHandler.post(() -> {
            if (isTranslating() && box == mTranslatorBox) {
                onFieldSelectionChanged(oldStart, oldEnd, start, end);
            }
        });
    }

    private final dev.flowtype.ime.TranslatorBar.Listener mTranslatorListener =
            new dev.flowtype.ime.TranslatorBar.Listener() {
        @Override
        public void onInsertTranslation(final String text) {
            final android.view.inputmethod.InputConnection app =
                    LatinIME.super.getCurrentInputConnection();
            if (!isTranslatorOpen() || app == null || text.isEmpty()) return;
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    Constants.CODE_UNSPECIFIED, mTranslatorBar);
            if (mDictation != null) mDictation.pause(); // voice mode stays, for the next text
            mInputLogic.finishInput();
            final String inserted =
                    dev.flowtype.ime.TranslatorBox.spaced(app.getTextBeforeCursor(1, 0), text);
            app.commitText(inserted, 1);
            mTranslatorBar.say(R.string.flow_translator_said_inserted);
            mAppEditedAt = android.os.SystemClock.uptimeMillis();
            mTranslatorBox.setText("");
            if (isTranslating()) {
                startInTranslatorBox(true /* restarting */);
                return;
            }
            if (mAppSelStart >= 0) {
                mAppSelStart = Math.min(mAppSelStart, mAppSelEnd) + inserted.length();
                mAppSelEnd = mAppSelStart;
            }
            startInApp(LatinIME.super.getCurrentInputEditorInfo(), true /* restarting */);
        }

        @Override
        public void onSpeak(final boolean left, final String text) {
            if (!isTranslatorOpen()) return;
            // The microphone would hear it.
            if (mDictation != null) mDictation.pause();
            mSpeaker.toggle(left, text);
        }

        @Override
        public void onTouchBox() {
            if (!isTranslatorOpen() || isTranslating()) return;
            typeInTranslator();
            mTranslatorBar.sayTyping(true);
        }

        private void feedback() {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    Constants.CODE_UNSPECIFIED, mTranslatorBar);
        }

        @Override
        public void onCloseTranslator() {
            feedback();
            toggleTranslator();
        }

        @Override
        public void onClearTranslator() {
            if (!isTranslatorOpen()) return;
            feedback();
            if (!isTranslating()) { // the user is typing in the app, and goes on there
                mTranslatorBox.setText("");
                return;
            }
            if (mDictation != null) mDictation.pause(); // what was being said goes too
            mInputLogic.finishInput();
            mTranslatorBox.setText("");
            startInTranslatorBox(true /* restarting */);
        }

        @Override
        public void onSwapLanguages() {
            if (!isTranslatorOpen()) return;
            // The translation is in the language that is now on the left, so it goes there.
            change(mTranslatorLanguages.swapped(), mTranslatorBar.translation());
        }

        @Override
        public void onPickLanguage(final boolean left, final String language) {
            if (isTranslatorOpen()) change(mTranslatorLanguages.with(left, language), "");
        }

        private void change(final dev.flowtype.ime.TranslatorLanguages languages,
                final String text) {
            feedback();
            if (languages.equals(mTranslatorLanguages)) return;
            mTranslatorLanguages = languages;
            languages.save(dev.flowtype.ime.FlowPrefs.get(LatinIME.this));
            typeInTranslator(); // what comes next is about the translation
            if (mDictation != null) mDictation.interrupt();
            mInputLogic.finishInput();
            mTranslatorBar.setLanguages(languages);
            mTranslatorBar.sayLanguages();
            mTranslations.setLanguages(languages.from, languages.to);
            mSpeaker.setLanguages(languages.from, languages.to);
            if (!text.isEmpty()) mTranslatorBox.setText(text);
            mTranslatorBoxInfo = dev.flowtype.ime.TranslatorBar.boxInfo(
                    LatinIME.super.getCurrentInputEditorInfo(), getPackageName(),
                    languages.typesEnglish());
            startInTranslatorBox(false /* restarting */);
        }
    };

    // FlowType: clipboard history (dev.flowtype.ime.ClipboardWatcher), off by default.
    private final dev.flowtype.ime.ClipboardWatcher mClipboard =
            new dev.flowtype.ime.ClipboardWatcher(this, this::isInPrivateField,
                    this::onCopiedTextsChanged);
    /** Set when the keyboard opens, as it asks Android whether the phone is locked. */
    private boolean mClipboardOffered;
    /** Also set only then, and in the panel, so the bar never comes or goes while typing. */
    private boolean mClipboardOpensBar;
    /** The copied text on the bar's paste button, which goes away as soon as something is typed. */
    private String mPasteOffer;

    private void onCopiedTextsChanged() {
        if (mPasteOffer == null || mKeyboardSwitcher.isShowingPanel()) return;
        final String offer = mClipboard.offerFor(getCurrentInputEditorInfo());
        if (mPasteOffer.equals(offer)) return;
        mPasteOffer = offer;
        setNeutralSuggestionStrip();
    }

    private void dropPasteOffer() {
        if (mPasteOffer == null) return;
        mPasteOffer = null;
        setNeutralSuggestionStrip();
    }

    @Override
    public void pasteOffered() {
        // Asked again: the phone may have been locked since, or the text forgotten.
        final String text = mClipboard.offerFor(getCurrentInputEditorInfo());
        if (mPasteOffer != null && mPasteOffer.equals(text)) pasteCopied(text); else dropPasteOffer();
    }

    /** Exactly as copied: the word before it stays as typed, and no spaces are added. */
    private void pasteCopied(final String text) {
        mPasteOffer = null;
        if (mDictation != null) mDictation.interrupt();
        mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        final RichInputConnection connection = mInputLogic.mConnection;
        connection.beginBatchEdit();
        connection.commitText(text, 1);
        connection.endBatchEdit();
        mInputLogic.afterEmoji();
        setNeutralSuggestionStrip();
        mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                getCurrentRecapitalizeState());
    }

    /** Futhok: whether the bar's autocorrect button belongs in this field (FieldCorrection). */
    private boolean isCorrectionOffered() {
        return mSettings.getCurrent().mAutoCorrectEnabled && getCurrentInputStarted()
                && !isTranslatorOpen() && !isSearchingEmoji()
                && dev.flowtype.ime.FieldCorrection.isOffered(getCurrentInputEditorInfo(),
                        getPackageName());
    }

    private boolean isCorrectionOn() {
        return dev.flowtype.ime.FieldCorrection.isOn(dev.flowtype.ime.FlowPrefs.get(this),
                getCurrentInputEditorInfo(), getPackageName());
    }

    // Futhok: a tap on the bar's autocorrect button.
    @Override
    public void toggleFieldCorrection() {
        if (!isCorrectionOffered()) return;
        final boolean on = !isCorrectionOn();
        // The word being typed stays as it is.
        mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        dev.flowtype.ime.FieldCorrection.set(dev.flowtype.ime.FlowPrefs.get(this),
                getCurrentInputEditorInfo(), getPackageName(), on);
        loadSettings();
        final SettingsValues settings = mSettings.getCurrent();
        if (settings.mAutoCorrectionEnabledPerUserSettings) {
            mInputLogic.mSuggest.setAutoCorrectionThreshold(settings.mAutoCorrectionThreshold);
        }
        setNeutralSuggestionStrip();
        if (on) mHandler.postResumeSuggestions(false /* shouldDelay */);
        dev.flowtype.ime.ScreenReader.say(mInputView, getString(on
                ? R.string.flow_correction_on : R.string.flow_correction_off));
    }

    private boolean isInPrivateField() {
        final EditorInfo field = getCurrentInputStarted() ? getCurrentInputEditorInfo() : null;
        return field != null
                && new InputAttributes(field, isFullscreenMode(), getPackageName()).mNoLearning;
    }

    @Override
    public boolean offersClipboard() {
        return mClipboardOffered;
    }

    @Override
    public void openClipboard() {
        if (!mClipboard.isOffered()) return;
        if (mDictation != null) mDictation.interrupt(); // the panel would hide that it is listening
        mSuggestionStripView.dismissMoreSuggestionsPanel();
        mKeyboardSwitcher.openClipboard(mClipboard.texts());
    }

    public final dev.flowtype.ime.ClipboardPanel.Listener mClipboardListener =
            new dev.flowtype.ime.ClipboardPanel.Listener() {
        private void feedback() {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    Constants.CODE_UNSPECIFIED, mInputView);
        }

        private void refresh() {
            ((dev.flowtype.ime.ClipboardPanel) mInputView.findViewById(R.id.clipboard_panel))
                    .show(mClipboard.texts());
        }

        @Override
        public void onPaste(final String text) {
            feedback();
            mKeyboardSwitcher.closeClipboard();
            pasteCopied(text);
        }

        @Override
        public void onDelete(final String text) {
            feedback();
            mClipboard.remove(text);
            refresh();
            dev.flowtype.ime.ScreenReader.say(mInputView,
                    getString(R.string.flow_clipboard_deleted));
        }

        @Override
        public void onDeleteAll() {
            feedback();
            mClipboard.clear();
            refresh();
            dev.flowtype.ime.ScreenReader.say(mInputView,
                    getString(R.string.flow_clipboard_deleted));
        }

        @Override
        public void onLeave() {
            feedback();
            mKeyboardSwitcher.closeClipboard();
            // The last text may have been deleted.
            final boolean opensBar = mClipboard.opensBar(getCurrentInputEditorInfo());
            final String offer = mPasteOffer == null ? null
                    : mClipboard.offerFor(getCurrentInputEditorInfo());
            if (opensBar != mClipboardOpensBar || !java.util.Objects.equals(offer, mPasteOffer)) {
                mClipboardOpensBar = opensBar;
                mPasteOffer = offer;
                setNeutralSuggestionStrip();
            }
        }
    };

    @Override
    public void startPlacementEditor() {
        if (mInputView == null || mPlacementEditor == null) return;
        closeTranslator(); // the editor arranges the keyboard as it usually is
        mInputView.setMinimumHeight(screenHeight());
        mPlacementEditor.onOpened();
        mPlacementEditor.setVisibility(View.VISIBLE);
        dev.flowtype.ime.ScreenReader.coverAround(mPlacementEditor, true);
        mInputView.requestLayout();
        mInputView.post(mPlacementEditor::sync);
    }

    private void closePlacementEditor() {
        if (mPlacementEditor == null || mPlacementEditor.getVisibility() != View.VISIBLE) return;
        mPlacementEditor.setVisibility(View.GONE);
        dev.flowtype.ime.ScreenReader.coverAround(mPlacementEditor, false);
        mKeyboardSwitcher.getMainKeyboardView().setFlowKeepStraight(false);
        mInputView.setMinimumHeight(0);
        mInputView.requestLayout();
    }

    private boolean isPlacementEditorOpen() {
        return mPlacementEditor != null && mPlacementEditor.getVisibility() == View.VISIBLE;
    }

    private void reloadForPlacement() {
        loadKeyboard();
        applyPlacement();
        mInputView.post(mPlacementEditor::sync);
    }

    private final dev.flowtype.ime.PlacementEditorView.Host mPlacementHost =
            new dev.flowtype.ime.PlacementEditorView.Host() {
        private int defaultKeyboardHeight() {
            return dev.flowtype.ime.NumberRow.defaultKeyboardHeight(placementContext());
        }

        @Override
        public android.graphics.RectF keyboardRect() {
            final View frame = mInputView.findViewById(R.id.main_keyboard_frame);
            return new android.graphics.RectF(frame.getLeft(), frame.getTop(), frame.getRight(),
                    frame.getBottom());
        }

        @Override
        public int bottomEdge() {
            return mInputView.getHeight() - mBottomInset;
        }

        // The angle the split halves are turned by now, and how far each half reaches.
        private float tiltDegrees() {
            final dev.flowtype.ime.SplitTilt tilt =
                    mKeyboardSwitcher.getMainKeyboardView().getFlowTilt();
            return tilt == null ? 0 : tilt.degrees;
        }

        private float halfWidth() {
            final com.android.inputmethod.keyboard.Keyboard keyboard =
                    mKeyboardSwitcher.getKeyboard();
            return keyboard == null ? 0 : dev.flowtype.ime.SplitTilt.reach(keyboard,
                    mKeyboardSwitcher.flowLettersKeyboard());
        }

        private int heightAt(final float scale) {
            final float straight = defaultKeyboardHeight() * scale;
            final com.android.inputmethod.keyboard.Keyboard keyboard =
                    mKeyboardSwitcher.getKeyboard();
            return stripHeight() + (keyboard == null ? Math.round(straight)
                    : dev.flowtype.ime.SplitTilt.tiltedHeight(tiltDegrees(),
                            keyboard.mOccupiedWidth, straight, halfWidth()));
        }

        @Override
        public int tilt() {
            final com.android.inputmethod.keyboard.MainKeyboardView view =
                    mKeyboardSwitcher.getMainKeyboardView();
            if (halfWidth() <= 0 || com.android.inputmethod.accessibility.AccessibilityUtils
                    .getInstance().isTouchExplorationEnabled()) {
                return -1;
            }
            return dev.flowtype.ime.SplitTilt.chosen(view.getContext());
        }

        @Override
        public void onTilt(final int degrees, final boolean chosen) {
            final com.android.inputmethod.keyboard.MainKeyboardView view =
                    mKeyboardSwitcher.getMainKeyboardView();
            if (chosen) {
                dev.flowtype.ime.KeyboardPlacement.saveTilt(view.getContext(), degrees);
                reloadForPlacement();
            } else {
                view.showFlowTilt(degrees);
            }
        }

        @Override
        public int minHeight() {
            return heightAt(dev.flowtype.ime.KeyboardPlacement.MIN_HEIGHT_SCALE);
        }

        @Override
        public int maxHeight() {
            return heightAt(dev.flowtype.ime.KeyboardPlacement.MAX_HEIGHT_SCALE);
        }

        @Override
        public int minWidth() {
            return Math.round(com.android.inputmethod.latin.utils.ResourceUtils.getDefaultKeyboardWidth(placementContext())
                    * dev.flowtype.ime.KeyboardPlacement.MIN_WIDTH_FRACTION);
        }

        @Override
        public void onRectChosen(final android.graphics.RectF r) {
            final Context context = placementContext();
            // The size that is kept is the straight keyboard's.
            final com.android.inputmethod.keyboard.Keyboard keyboard =
                    mKeyboardSwitcher.getKeyboard();
            final float scaled = keyboard == null ? 1 : r.width() / keyboard.mOccupiedWidth;
            final float keys = dev.flowtype.ime.SplitTilt.straightHeight(tiltDegrees(), r.width(),
                    r.height() - stripHeight(), halfWidth() * scaled);
            final float top = r.bottom - stripHeight() - keys;
            dev.flowtype.ime.KeyboardPlacement.save(context,
                    dev.flowtype.ime.KeyboardPlacement.fromRect(r.left, top, r.right, r.bottom,
                            com.android.inputmethod.latin.utils.ResourceUtils.getDefaultKeyboardWidth(context), bottomEdge(),
                            screenHeight(), stripHeight(), defaultKeyboardHeight()));
            reloadForPlacement();
        }

        @Override
        public void onReset() {
            dev.flowtype.ime.KeyboardPlacement.reset(placementContext());
            reloadForPlacement();
        }

        @Override
        public void onDone() {
            closePlacementEditor();
        }

        @Override
        public void onSettings() {
            closePlacementEditor();
            launchSettings(SettingsActivity.EXTRA_ENTRY_VALUE_LONG_PRESS_COMMA);
        }

        @Override
        public void onReport() {
            closePlacementEditor();
            launchSettings(SettingsActivity.EXTRA_ENTRY_VALUE_LONG_PRESS_COMMA, true);
        }

        @Override
        public dev.flowtype.ime.PlacementEditorView.Keys keys() {
            final com.android.inputmethod.keyboard.MainKeyboardView view =
                    mKeyboardSwitcher.getMainKeyboardView();
            final com.android.inputmethod.keyboard.Keyboard keyboard =
                    mKeyboardSwitcher.getKeyboard();
            if (view == null || keyboard == null || keyboard.mFlowRows.isEmpty()) return null;
            final int[] at = new int[2], editorAt = new int[2];
            view.getLocationInWindow(at);
            mPlacementEditor.getLocationInWindow(editorAt);
            // The gap inside a key's slot: from any key not stretched to an edge.
            int gap = Integer.MAX_VALUE;
            for (final com.android.inputmethod.keyboard.Key key : keyboard.getSortedKeys()) {
                if (key.isSpacer()) continue;
                gap = Math.min(gap, key.getHitBox().width() - 1 - key.getWidth());
            }
            if (gap == Integer.MAX_VALUE || gap < 0) gap = 0;
            return new dev.flowtype.ime.PlacementEditorView.Keys(keyboard.mFlowRows,
                    keyboard.mBaseWidth, at[0] - editorAt[0] + view.getPaddingLeft(),
                    at[1] - editorAt[1] + view.getPaddingTop(), gap, keyboard.mVerticalGap,
                    dev.flowtype.ime.KeyWidths.load(placementContext(),
                            keyboard.mId.mIsSplitLayout),
                    dev.flowtype.ime.BarKeys.offered(), keyboard.mFlowGuestWidth,
                    item -> {
                        // A key's own icon, or the one an extra key has on the keyboard.
                        final int icon = item.icon != 0 ? item.icon
                                : com.android.inputmethod.keyboard.internal.KeyboardIconsSet
                                        .flowIconId(item.code);
                        if (icon == 0) return null;
                        final android.graphics.drawable.Drawable drawable =
                                keyboard.mIconsSet.getIconDrawable(icon);
                        return drawable == null || drawable.getConstantState() == null ? null
                                : drawable.getConstantState().newDrawable(getResources()).mutate();
                    });
        }

        @Override
        public void onKeysMode(final boolean on) {
            // Single keys are changed on the straight layout.
            mKeyboardSwitcher.getMainKeyboardView().setFlowKeepStraight(on);
            mInputView.post(mPlacementEditor::sync);
            final com.android.inputmethod.keyboard.Keyboard keyboard =
                    mKeyboardSwitcher.getKeyboard();
            if (on && (keyboard == null || !keyboard.mId.isAlphabetKeyboard())) {
                mKeyboardSwitcher.setAlphabetKeyboard();
                mInputView.post(mPlacementEditor::sync);
            }
        }

        @Override
        public void onKeyEditsChosen(final dev.flowtype.ime.KeyWidths.Edits edits) {
            final com.android.inputmethod.keyboard.Keyboard keyboard =
                    mKeyboardSwitcher.getKeyboard();
            if (keyboard == null) return;
            dev.flowtype.ime.KeyWidths.save(placementContext(), keyboard.mId.mIsSplitLayout,
                    edits);
            // Built keyboards are cached; rebuild them with the new widths.
            com.android.inputmethod.keyboard.KeyboardLayoutSet.onKeyboardThemeChanged();
            reloadForPlacement();
        }
    };

    @Override
    public void setCandidatesView(final View view) {
        // To ensure that CandidatesView will never be set.
    }

    @Override
    public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {
        mHandler.onStartInput(editorInfo, restarting);
    }

    @Override
    public void onStartInputView(final EditorInfo editorInfo, final boolean restarting) {
        mHandler.onStartInputView(editorInfo, restarting);
        mStatsUtilsManager.onStartInputView();
    }

    @Override
    public void onFinishInputView(final boolean finishingInput) {
        StatsUtils.onFinishInputView();
        mHandler.onFinishInputView(finishingInput);
        mStatsUtilsManager.onFinishInputView();
        mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;
        onCursorControl(false); // FlowType: drop the close-up and its text
    }

    @Override
    public void onFinishInput() {
        mHandler.onFinishInput();
    }

    @Override
    public void onCurrentInputMethodSubtypeChanged(final InputMethodSubtype subtype) {
        // Note that the calling sequence of onCreate() and onCurrentInputMethodSubtypeChanged()
        // is not guaranteed. It may even be called at the same time on a different thread.
        InputMethodSubtype oldSubtype = mRichImm.getCurrentSubtype().getRawSubtype();
        StatsUtils.onSubtypeChanged(oldSubtype, subtype);
        mRichImm.onSubtypeChanged(subtype);
        mInputLogic.onSubtypeChanged(SubtypeLocaleUtils.getCombiningRulesExtraValue(subtype),
                mSettings.getCurrent());
        loadKeyboard();
    }

    void onStartInputInternal(final EditorInfo editorInfo, final boolean restarting) {
        super.onStartInput(editorInfo, restarting);
        if (editorInfo != null) { // FlowType
            mAppSelStart = editorInfo.initialSelStart;
            mAppSelEnd = editorInfo.initialSelEnd;
        }

        // If the primary hint language does not match the current subtype language, then try
        // to switch to the primary hint language.
        // TODO: Support all the locales in EditorInfo#hintLocales.
        final Locale primaryHintLocale = EditorInfoCompatUtils.getPrimaryHintLocale(editorInfo);
        if (primaryHintLocale == null) {
            return;
        }
        final InputMethodSubtype newSubtype = mRichImm.findSubtypeByLocale(primaryHintLocale);
        if (newSubtype == null || newSubtype.equals(mRichImm.getCurrentSubtype().getRawSubtype())) {
            return;
        }
        mHandler.postSwitchLanguage(newSubtype);
    }

    @SuppressWarnings("deprecation")
    void onStartInputViewInternal(final EditorInfo editorInfo, final boolean restarting) {
        // FlowType: the app's field starts while the translator is open.
        if (mTranslatorBox != null && editorInfo != mTranslatorBoxInfo
                && keepTranslating(editorInfo)) {
            return;
        }
        mSwipePracticePrompt = dev.flowtype.ime.SwipeRecorder.practicePrompt(this, editorInfo);
        mTapPractice = dev.flowtype.ime.TapRecorder.forField(this, editorInfo, mTapPractice);
        mTapTuning = dev.flowtype.ime.TapTuning.forField(this, editorInfo, mTapTuning);
        dev.flowtype.ime.TapTargets.get(this).onStart(mDisplayContext, mTapPractice != null);
        super.onStartInputView(editorInfo, restarting);
        if (isTranslatorOpen()) { // FlowType: after unfolding, a field of no type may have come before
            mTranslatorOffered = true;
        } else {
            mTranslatorOffered = dev.flowtype.ime.TranslatorBar.fits(editorInfo)
                    && (dev.flowtype.ime.FlowPrefs.get(this).getBoolean(
                                    dev.flowtype.ime.TranslatorBar.PREF, false)
                            || dev.flowtype.ime.TranslatorBar.opensIn(editorInfo, getPackageName(),
                                    BuildConfig.DEBUG));
        }
        mClipboardOffered = mClipboard.isOffered(); // FlowType
        mClipboardOpensBar = mClipboard.opensBar(editorInfo);
        // The same field again: a button that was used or typed past stays away.
        mPasteOffer = restarting && mPasteOffer == null ? null : mClipboard.offerFor(editorInfo);

        mDictionaryFacilitator.onStartInput();
        // Switch to the null consumer to handle cases leading to early exit below, for which we
        // also wouldn't be consuming gesture data.
        mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;
        mRichImm.refreshSubtypeCaches();
        final KeyboardSwitcher switcher = mKeyboardSwitcher;
        switcher.updateKeyboardTheme(mDisplayContext);
        final MainKeyboardView mainKeyboardView = switcher.getMainKeyboardView();
        // If we are starting input in a different text field from before, we'll have to reload
        // settings, so currentSettingsValues can't be final.
        SettingsValues currentSettingsValues = mSettings.getCurrent();

        if (editorInfo == null) {
            Log.e(TAG, "Null EditorInfo in onStartInputView()");
            if (DebugFlags.DEBUG_ENABLED) {
                throw new NullPointerException("Null EditorInfo in onStartInputView()");
            }
            return;
        }
        if (DebugFlags.DEBUG_ENABLED) {
            Log.d(TAG, "onStartInputView: editorInfo:"
                    + String.format("inputType=0x%08x imeOptions=0x%08x",
                            editorInfo.inputType, editorInfo.imeOptions));
            Log.d(TAG, "All caps = "
                    + ((editorInfo.inputType & InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0)
                    + ", sentence caps = "
                    + ((editorInfo.inputType & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0)
                    + ", word caps = "
                    + ((editorInfo.inputType & InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0));
        }
        Log.i(TAG, "Starting input. Cursor position = "
                + editorInfo.initialSelStart + "," + editorInfo.initialSelEnd);
        // TODO: Consolidate these checks with {@link InputAttributes}.
        if (InputAttributes.inPrivateImeOptions(null, NO_MICROPHONE_COMPAT, editorInfo)) {
            Log.w(TAG, "Deprecated private IME option specified: " + editorInfo.privateImeOptions);
            Log.w(TAG, "Use " + getPackageName() + "." + NO_MICROPHONE + " instead");
        }
        if (InputAttributes.inPrivateImeOptions(getPackageName(), FORCE_ASCII, editorInfo)) {
            Log.w(TAG, "Deprecated private IME option specified: " + editorInfo.privateImeOptions);
            Log.w(TAG, "Use EditorInfo.IME_FLAG_FORCE_ASCII flag instead");
        }

        // In landscape mode, this method gets called without the input view being created.
        if (mainKeyboardView == null) {
            return;
        }

        // Update to a gesture consumer with the current editor and IME state.
        mGestureConsumer = GestureConsumer.newInstance(editorInfo,
                mInputLogic.getPrivateCommandPerformer(),
                mRichImm.getCurrentSubtypeLocale(),
                switcher.getKeyboard());

        // Forward this event to the accessibility utilities, if enabled.
        final AccessibilityUtils accessUtils = AccessibilityUtils.getInstance();
        if (accessUtils.isTouchExplorationEnabled()) {
            accessUtils.onStartInputViewInternal(mainKeyboardView, editorInfo, restarting);
        }

        final boolean inputTypeChanged = !currentSettingsValues.isSameInputType(editorInfo);
        final boolean isDifferentTextField = !restarting || inputTypeChanged;

        StatsUtils.onStartInputView(editorInfo.inputType,
                Settings.getInstance().getCurrent().mDisplayOrientation,
                !isDifferentTextField);

        // The EditorInfo might have a flag that affects fullscreen mode.
        // Note: This call should be done by InputMethodService?
        updateFullscreenMode();

        // ALERT: settings have not been reloaded and there is a chance they may be stale.
        // In the practice, if it is, we should have gotten onConfigurationChanged so it should
        // be fine, but this is horribly confusing and must be fixed AS SOON AS POSSIBLE.

        // In some cases the input connection has not been reset yet and we can't access it. In
        // this case we will need to call loadKeyboard() later, when it's accessible, so that we
        // can go into the correct mode, so we need to do some housekeeping here.
        final boolean needToCallLoadKeyboardLater;
        final Suggest suggest = mInputLogic.mSuggest;
        if (!isImeSuppressedByHardwareKeyboard()) {
            // The app calling setText() has the effect of clearing the composing
            // span, so we should reset our state unconditionally, even if restarting is true.
            // We also tell the input logic about the combining rules for the current subtype, so
            // it can adjust its combiners if needed.
            mInputLogic.startInput(mRichImm.getCombiningRulesExtraValueOfCurrentSubtype(),
                    currentSettingsValues);

            resetDictionaryFacilitatorIfNecessary();

            // TODO[IL]: Can the following be moved to InputLogic#startInput?
            if (!mInputLogic.mConnection.resetCachesUponCursorMoveAndReturnSuccess(
                    editorInfo.initialSelStart, editorInfo.initialSelEnd,
                    false /* shouldFinishComposition */)) {
                // Sometimes, while rotating, for some reason the framework tells the app we are not
                // connected to it and that means we can't refresh the cache. In this case, schedule
                // a refresh later.
                // We try resetting the caches up to 5 times before giving up.
                mHandler.postResetCaches(isDifferentTextField, 5 /* remainingTries */);
                // mLastSelection{Start,End} are reset later in this method, no need to do it here
                needToCallLoadKeyboardLater = true;
            } else {
                // When rotating, and when input is starting again in a field from where the focus
                // didn't move (the keyboard having been closed with the back key),
                // initialSelStart and initialSelEnd sometimes are lying. Make a best effort to
                // work around this bug.
                mInputLogic.mConnection.tryFixLyingCursorPosition();
                mHandler.postResumeSuggestionsForStartInput(true /* shouldDelay */);
                needToCallLoadKeyboardLater = false;
            }
        } else {
            // If we have a hardware keyboard we don't need to call loadKeyboard later anyway.
            needToCallLoadKeyboardLater = false;
        }

        if (isDifferentTextField ||
                !currentSettingsValues.hasSameOrientation(getResources().getConfiguration())) {
            loadSettings();
        }
        if (isDifferentTextField) {
            mainKeyboardView.closing();
            currentSettingsValues = mSettings.getCurrent();

            if (currentSettingsValues.mAutoCorrectionEnabledPerUserSettings) {
                suggest.setAutoCorrectionThreshold(
                        currentSettingsValues.mAutoCorrectionThreshold);
            }
            suggest.setPlausibilityThreshold(currentSettingsValues.mPlausibilityThreshold);

            switcher.loadKeyboard(editorInfo, currentSettingsValues, getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
            if (needToCallLoadKeyboardLater) {
                // If we need to call loadKeyboard again later, we need to save its state now. The
                // later call will be done in #retryResetCaches.
                switcher.saveKeyboardState();
            }
        } else if (restarting) {
            // TODO: Come up with a more comprehensive way to reset the keyboard layout when
            // a keyboard layout set doesn't get reloaded in this method.
            switcher.resetKeyboardStateToAlphabet(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
            // In apps like Talk, we come here when the text is sent and the field gets emptied and
            // we need to re-evaluate the shift state, but not the whole layout which would be
            // disruptive.
            // Space state must be updated before calling updateShiftState
            switcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
        }
        // This will set the punctuation suggestions if next word suggestion is off;
        // otherwise it will clear the suggestion strip.
        setNeutralSuggestionStrip();

        mHandler.cancelUpdateSuggestionStrip();

        mainKeyboardView.setMainDictionaryAvailability(
                mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary());
        mainKeyboardView.setKeyPreviewPopupEnabled(currentSettingsValues.mKeyPreviewPopupOn,
                currentSettingsValues.mKeyPreviewPopupDismissDelay);
        mainKeyboardView.setSlidingKeyInputPreviewEnabled(
                currentSettingsValues.mSlidingKeyInputPreviewEnabled);
        mainKeyboardView.setGestureHandlingEnabledByUser(
                currentSettingsValues.mGestureInputEnabled,
                currentSettingsValues.mGestureTrailEnabled,
                currentSettingsValues.mGestureFloatingPreviewTextEnabled);

        // FlowType: input that moved to another field without the keyboard closing ends dictation.
        if (mDictation != null) mDictation.onShow(dictationField(editorInfo));
        // FlowType: some apps restart input after each emoji; only another field ends the search.
        if (isSearchingEmoji()) {
            if (dictationField(editorInfo).equals(mEmojiSearchField)
                    && !mKeyboardSwitcher.isShowingEmojiPalettes()) {
                mainKeyboardView.setGestureHandlingEnabledByUser(false, false, false);
            } else {
                closeEmojiSearch();
            }
        }
        if (TRACE) Debug.startMethodTracing("/data/trace/latinime");
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        // FlowType: in case the insets changed while the keyboard was hidden.
        if (mInputView != null) mInputView.requestApplyInsets();
        setNavigationBarVisibility(isInputViewShown());
    }

    @Override
    public void onWindowHidden() {
        super.onWindowHidden();
        closePlacementEditor(); // FlowType
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        setNavigationBarVisibility(false);
    }

    void onFinishInputInternal() {
        super.onFinishInput();
        if (mDictation != null) mDictation.onHide();

        mDictionaryFacilitator.onFinishInput(this);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
    }

    void onFinishInputViewInternal(final boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        if (mDictation != null) mDictation.onHide();
        dev.flowtype.ime.TapTargets.get(this).onFinish();
        closeEmojiSearch();
        mKeyboardSwitcher.closeClipboard();
        cleanupInternalStateForFinishInput();
        // FlowType: folding ends the input too, and starts it again.
        if (isTranslatorOpen()) setTranslatorWaiting();
    }

    private void cleanupInternalStateForFinishInput() {
        // Remove pending messages related to update suggestions
        mHandler.cancelUpdateSuggestionStrip();
        // Should do the following in onFinishInputInternal but until JB MR2 it's not called :(
        mInputLogic.finishInput();
    }

    protected void deallocateMemory() {
        mKeyboardSwitcher.deallocateMemory();
    }

    @Override
    public void onUpdateSelection(final int oldSelStart, final int oldSelEnd,
            final int newSelStart, final int newSelEnd,
            final int composingSpanStart, final int composingSpanEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                composingSpanStart, composingSpanEnd);
        // FlowType: the app's cursor is not what is being typed at while translating.
        final boolean moved = newSelStart != mAppSelStart || newSelEnd != mAppSelEnd;
        mAppSelStart = newSelStart;
        mAppSelEnd = newSelEnd;
        if (!isTranslating()) {
            onFieldSelectionChanged(oldSelStart, oldSelEnd, newSelStart, newSelEnd);
        } else if (moved && isTapInApp()) {
            typeInApp();
        }
    }

    /** The cursor moved in the field being edited: the app's, or the translator's box. */
    private void onFieldSelectionChanged(final int oldSelStart, final int oldSelEnd,
            final int newSelStart, final int newSelEnd) {
        // FlowType: a cursor moved by the user (not by dictation's own text) ends dictation.
        if (mDictation != null && !mInputLogic.mConnection.isBelatedExpectedUpdate(
                oldSelStart, newSelStart, oldSelEnd, newSelEnd)) {
            mDictation.onCursorMoved(newSelStart == newSelEnd);
        }
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "onUpdateSelection: oss=" + oldSelStart + ", ose=" + oldSelEnd
                    + ", nss=" + newSelStart + ", nse=" + newSelEnd);
        }

        // This call happens whether our view is displayed or not, but if it's not then we should
        // not attempt recorrection. This is true even with a hardware keyboard connected: if the
        // view is not displayed we have no means of showing suggestions anyway, and if it is then
        // we want to show suggestions anyway.
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (isInputViewShown()
                && mInputLogic.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                        settingsValues)) {
            mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
        }
        // FlowType: the close-up follows the cursor, gliding the way it moved.
        if (mCursorControlActive) {
            final int lines = mCloseUpPendingLines;
            mCloseUpPendingLines = 0;
            updateCursorCloseUp(lines != 0 ? 0 : newSelStart - oldSelStart, lines);
        }
    }

    /**
     * This is called when the user has clicked on the extracted text view,
     * when running in fullscreen mode.  The default implementation hides
     * the suggestions view when this happens, but only if the extracted text
     * editor has a vertical scroll bar because its text doesn't fit.
     * Here we override the behavior due to the possibility that a re-correction could
     * cause the suggestions strip to disappear and re-appear.
     */
    @Override
    public void onExtractedTextClicked() {
        if (mSettings.getCurrent().needsToLookupSuggestions()) {
            return;
        }

        super.onExtractedTextClicked();
    }

    /**
     * This is called when the user has performed a cursor movement in the
     * extracted text view, when it is running in fullscreen mode.  The default
     * implementation hides the suggestions view when a vertical movement
     * happens, but only if the extracted text editor has a vertical scroll bar
     * because its text doesn't fit.
     * Here we override the behavior due to the possibility that a re-correction could
     * cause the suggestions strip to disappear and re-appear.
     */
    @Override
    public void onExtractedCursorMovement(final int dx, final int dy) {
        if (mSettings.getCurrent().needsToLookupSuggestions()) {
            return;
        }

        super.onExtractedCursorMovement(dx, dy);
    }

    @Override
    public void hideWindow() {
        mKeyboardSwitcher.onHideWindow();

        if (TRACE) Debug.stopMethodTracing();
        if (isShowingOptionDialog()) {
            mOptionsDialog.dismiss();
            mOptionsDialog = null;
        }
        super.hideWindow();
    }

    @Override
    public void onDisplayCompletions(final CompletionInfo[] applicationSpecifiedCompletions) {
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "Received completions:");
            if (applicationSpecifiedCompletions != null) {
                for (int i = 0; i < applicationSpecifiedCompletions.length; i++) {
                    Log.i(TAG, "  #" + i); // FlowType: never log typed text
                }
            }
        }
        if (!mSettings.getCurrent().isApplicationSpecifiedCompletionsOn()) {
            return;
        }
        // If we have an update request in flight, we need to cancel it so it does not override
        // these completions.
        mHandler.cancelUpdateSuggestionStrip();
        if (applicationSpecifiedCompletions == null) {
            setNeutralSuggestionStrip();
            return;
        }

        final ArrayList<SuggestedWords.SuggestedWordInfo> applicationSuggestedWords =
                SuggestedWords.getFromApplicationSpecifiedCompletions(
                        applicationSpecifiedCompletions);
        final SuggestedWords suggestedWords = new SuggestedWords(applicationSuggestedWords,
                null /* rawSuggestions */,
                null /* typedWord */,
                false /* typedWordValid */,
                false /* willAutoCorrect */,
                false /* isObsoleteSuggestions */,
                SuggestedWords.INPUT_STYLE_APPLICATION_SPECIFIED /* inputStyle */,
                SuggestedWords.NOT_A_SEQUENCE_NUMBER);
        // When in fullscreen mode, show completions generated by the application forcibly
        setSuggestedWords(suggestedWords);
    }

    @Override
    public void onComputeInsets(final InputMethodService.Insets outInsets) {
        super.onComputeInsets(outInsets);
        // This method may be called before {@link #setInputView(View)}.
        if (mInputView == null) {
            return;
        }
        final SettingsValues settingsValues = mSettings.getCurrent();
        final View visibleKeyboardView = mKeyboardSwitcher.getVisibleKeyboardView();
        if (visibleKeyboardView == null || !hasSuggestionStripView()) {
            return;
        }
        final int inputHeight = mInputView.getHeight();
        if (isImeSuppressedByHardwareKeyboard() && !visibleKeyboardView.isShown()) {
            // If there is a hardware keyboard and a visible software keyboard view has been hidden,
            // no visual element will be shown on the screen.
            outInsets.contentTopInsets = inputHeight;
            outInsets.visibleTopInsets = inputHeight;
            mInsetsUpdater.setInsets(outInsets);
            return;
        }
        final int suggestionsHeight = (!mKeyboardSwitcher.isShowingPanel()
                && mSuggestionStripView.getVisibility() == View.VISIBLE)
                ? mSuggestionStripView.getHeight()
                // FlowType: the emoji search is above the keys in the strip's place.
                : isSearchingEmoji() ? mEmojiSearch.getHeight() : 0;
        // FlowType: subtract the navigation bar padding added in setInputView().
        final int visibleTopY = inputHeight - mInputView.getPaddingBottom()
                - visibleKeyboardView.getHeight() - suggestionsHeight
                - (isTranslatorOpen() && !mKeyboardSwitcher.isShowingPanel()
                        ? mTranslatorBar.getHeight() : 0);
        mSuggestionStripView.setMoreSuggestionsHeight(visibleTopY);
        // Need to set expanded touchable region only if a keyboard view is being shown.
        if (isPlacementEditorOpen()) {
            // FlowType: the placement editor takes every touch on the screen.
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
            outInsets.touchableRegion.set(0, 0, mInputView.getWidth(), inputHeight);
        } else if (visibleKeyboardView.isShown()) {
            // FlowType: the keyboard may be narrower than the screen and moved sideways.
            final View frame = mInputView.findViewById(R.id.main_keyboard_frame);
            final int touchLeft = frame.getLeft();
            final int touchTop = mKeyboardSwitcher.isShowingMoreKeysPanel() ? 0 : visibleTopY;
            final int touchRight = frame.getRight();
            final int touchBottom = inputHeight;
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
            outInsets.touchableRegion.set(touchLeft, touchTop, touchRight, touchBottom);
        }
        outInsets.contentTopInsets = visibleTopY;
        outInsets.visibleTopInsets = visibleTopY;
        mInsetsUpdater.setInsets(outInsets);
    }

    public void startShowingInputView(final boolean needsToLoadKeyboard) {
        mIsExecutingStartShowingInputView = true;
        // This {@link #showWindow(boolean)} will eventually call back
        // {@link #onEvaluateInputViewShown()}.
        showWindow(true /* showInput */);
        mIsExecutingStartShowingInputView = false;
        if (needsToLoadKeyboard) {
            loadKeyboard();
        }
    }

    public void stopShowingInputView() {
        showWindow(false /* showInput */);
    }

    @Override
    public boolean onShowInputRequested(final int flags, final boolean configChange) {
        if (isImeSuppressedByHardwareKeyboard()) {
            return true;
        }
        return super.onShowInputRequested(flags, configChange);
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        if (mIsExecutingStartShowingInputView) {
            return true;
        }
        return super.onEvaluateInputViewShown();
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        if (isTranslatorOpen()) return false; // FlowType: it would hide the app behind the bar
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (isImeSuppressedByHardwareKeyboard()) {
            // If there is a hardware keyboard, disable full screen mode.
            return false;
        }
        // Reread resource value here, because this method is called by the framework as needed.
        final boolean isFullscreenModeAllowed = Settings.readUseFullscreenMode(getResources());
        if (super.onEvaluateFullscreenMode() && isFullscreenModeAllowed) {
            // TODO: Remove this hack. Actually we should not really assume NO_EXTRACT_UI
            // implies NO_FULLSCREEN. However, the framework mistakenly does.  i.e. NO_EXTRACT_UI
            // without NO_FULLSCREEN doesn't work as expected. Because of this we need this
            // hack for now.  Let's get rid of this once the framework gets fixed.
            final EditorInfo ei = getCurrentInputEditorInfo();
            return !(ei != null && ((ei.imeOptions & EditorInfo.IME_FLAG_NO_EXTRACT_UI) != 0));
        }
        return false;
    }

    @Override
    public void updateFullscreenMode() {
        super.updateFullscreenMode();
        updateSoftInputWindowLayoutParameters();
    }

    private void updateSoftInputWindowLayoutParameters() {
        // Override layout parameters to expand {@link SoftInputWindow} to the entire screen.
        // See {@link InputMethodService#setinputView(View)} and
        // {@link SoftInputWindow#updateWidthHeight(WindowManager.LayoutParams)}.
        final Window window = getWindow().getWindow();
        ViewLayoutUtils.updateLayoutHeightOf(window, LayoutParams.MATCH_PARENT);
        // This method may be called before {@link #setInputView(View)}.
        if (mInputView != null) {
            // In non-fullscreen mode, {@link InputView} and its parent inputArea should expand to
            // the entire screen and be placed at the bottom of {@link SoftInputWindow}.
            // In fullscreen mode, these shouldn't expand to the entire screen and should be
            // coexistent with {@link #mExtractedArea} above.
            // See {@link InputMethodService#setInputView(View) and
            // com.android.internal.R.layout.input_method.xml.
            final int layoutHeight = isFullscreenMode()
                    ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT;
            final View inputArea = window.findViewById(android.R.id.inputArea);
            ViewLayoutUtils.updateLayoutHeightOf(inputArea, layoutHeight);
            ViewLayoutUtils.updateLayoutGravityOf(inputArea, Gravity.BOTTOM);
            ViewLayoutUtils.updateLayoutHeightOf(mInputView, layoutHeight);
        }
    }

    int getCurrentAutoCapsState() {
        return mInputLogic.getCurrentAutoCapsState(mSettings.getCurrent());
    }

    int getCurrentRecapitalizeState() {
        return mInputLogic.getCurrentRecapitalizeState();
    }

    /**
     * @param codePoints code points to get coordinates for.
     * @return x,y coordinates for this keyboard, as a flattened array.
     */
    public int[] getCoordinatesForCurrentKeyboard(final int[] codePoints) {
        final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        if (null == keyboard) {
            return CoordinateUtils.newCoordinateArray(codePoints.length,
                    Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE);
        }
        return keyboard.getCoordinates(codePoints);
    }

    // Callback for the {@link SuggestionStripView}, to call when the important notice strip is
    // pressed.
    @Override
    public void showImportantNoticeContents() {
        PermissionsManager.get(this).requestPermissions(
                this /* PermissionsResultCallback */,
                null /* activity */, permission.READ_CONTACTS);
    }

    @Override
    public void onRequestPermissionsResult(boolean allGranted) {
        ImportantNoticeUtils.updateContactsNoticeShown(this /* context */);
        setNeutralSuggestionStrip();
    }

    public void displaySettingsDialog() {
        if (isShowingOptionDialog()) {
            return;
        }
        showSubtypeSelectorAndSettings();
    }

    @Override
    public boolean onCustomRequest(final int requestCode) {
        if (isShowingOptionDialog()) return false;
        switch (requestCode) {
        case Constants.CUSTOM_CODE_SHOW_INPUT_METHOD_PICKER:
            if (mRichImm.hasMultipleEnabledIMEsOrSubtypes(true /* include aux subtypes */)) {
                mRichImm.getInputMethodManager().showInputMethodPicker();
                return true;
            }
            return false;
        }
        return false;
    }

    private boolean isShowingOptionDialog() {
        return mOptionsDialog != null && mOptionsDialog.isShowing();
    }

    public void switchLanguage(final InputMethodSubtype subtype) {
        final IBinder token = getWindow().getWindow().getAttributes().token;
        mRichImm.setInputMethodAndSubtype(token, subtype);
    }

    // TODO: Revise the language switch key behavior to make it much smarter and more reasonable.
    public void switchToNextSubtype() {
        final IBinder token = getWindow().getWindow().getAttributes().token;
        if (shouldSwitchToOtherInputMethods()) {
            mRichImm.switchToNextInputMethod(token, false /* onlyCurrentIme */);
            return;
        }
        mSubtypeState.switchSubtype(token, mRichImm);
    }

    // TODO: Instead of checking for alphabetic keyboard here, separate keycodes for
    // alphabetic shift and shift while in symbol layout and get rid of this method.
    private int getCodePointForKeyboard(final int codePoint) {
        if (Constants.CODE_SHIFT == codePoint) {
            final Keyboard currentKeyboard = mKeyboardSwitcher.getKeyboard();
            if (null != currentKeyboard && currentKeyboard.mId.isAlphabetKeyboard()) {
                return codePoint;
            }
            return Constants.CODE_SYMBOL_SHIFT;
        }
        return codePoint;
    }

    // Implementation of {@link KeyboardActionListener}.
    @Override
    public void onCodeInput(final int codePoint, final int x, final int y,
            final boolean isKeyRepeat) {
        // FlowType: the bar's buttons as keys of the keyboard (dev.flowtype.ime.KeyWidths.EXTRAS).
        switch (codePoint) {
            case dev.flowtype.ime.KeyWidths.CODE_LAYOUT:
                startPlacementEditor();
                return;
            case dev.flowtype.ime.KeyWidths.CODE_CLIPBOARD:
                openClipboard();
                return;
            case dev.flowtype.ime.KeyWidths.CODE_TRANSLATOR:
                toggleTranslator();
                return;
            case Constants.CODE_SHORTCUT:
                // A mic key among the keys has its touches taken (mMicKeyAmongTheKeys). What gets
                // here is a screen reader's double tap, which opens voice mode as it does in the
                // bar, or a finger that joined others, which opens it only where a tap does.
                if (x != Constants.SUGGESTION_STRIP_COORDINATE && mDictation != null
                        && !mDictation.inVoiceMode()) {
                    if (dev.flowtype.ime.ScreenReader.isOn(this)
                            || dev.flowtype.ime.Dictation.MIC_TAP.equals(
                                    mSettings.getCurrent().mMicKey)) {
                        onVoiceHold();
                    }
                    return;
                }
                break;
            default:
                break;
        }
        // TODO: this processing does not belong inside LatinIME, the caller should be doing this.
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        // x and y include some padding, but everything down the line (especially native
        // code) needs the coordinates in the keyboard frame.
        // TODO: We should reconsider which coordinate system should be used to represent
        // keyboard event. Also we should pull this up -- LatinIME has no business doing
        // this transformation, it should be done already before calling onEvent.
        int keyX = mainKeyboardView.getKeyX(x);
        int keyY = mainKeyboardView.getKeyY(y);
        // With a screen reader every tap is in the middle of its key, which says nothing about aim.
        final boolean aimed = !dev.flowtype.ime.ScreenReader.isOn();
        if (mTapPractice != null && aimed) {
            mTapPractice.onTap(this, mKeyboardSwitcher.getKeyboard(), codePoint, keyX, keyY,
                    android.os.SystemClock.uptimeMillis());
        }
        if (mTapTuning != null && aimed) {
            mTapTuning.onTap(this, mKeyboardSwitcher.getKeyboard(), codePoint, keyX, keyY);
        }
        dev.flowtype.ime.TapTargets.get(this).onKey(codePoint);
        if (aimed && Constants.isValidCoordinate(x)
                && dev.flowtype.ime.TapTargets.isLetter(codePoint)) {
            // FlowType: autocorrect is told where the finger was aiming.
            final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
            if (keyboard != null) {
                final int[] at = dev.flowtype.ime.TapTargets.get(this).passOn(keyboard,
                        keyboard.getKey(codePoint), keyX, keyY);
                keyX = at[0];
                keyY = at[1];
            }
        }
        final Event event = createSoftwareKeypressEvent(getCodePointForKeyboard(codePoint),
                keyX, keyY, isKeyRepeat);
        onEvent(event);
    }

    // This method is public for testability of LatinIME, but also in the future it should
    // completely replace #onCodeInput.
    public void onEvent(@Nonnull final Event event) {
        if (Constants.CODE_SHORTCUT == event.mKeyCode) {
            // FlowType: dictation instead of switching to the system's voice keyboard.
            if (mDictation != null) mDictation.onKey(dictationField(getCurrentInputEditorInfo()));
            return;
        }
        if (Constants.CODE_NUMBER_PAD_SIDE == event.mKeyCode) {
            dev.flowtype.ime.NumberPad.changeSide(this);
            // After the touch that got here, which still needs the keys as they are.
            mInputView.post(() -> {
                com.android.inputmethod.keyboard.KeyboardLayoutSet.onKeyboardThemeChanged(); // forgets the pads built so far
                mKeyboardSwitcher.saveKeyboardState(); // a phone pad may be on its symbols
                loadKeyboard();
            });
            return;
        }
        // FlowType: while searching for emoji, the keys type into the search box.
        if (isSearchingEmoji() && typeIntoEmojiSearch(event)) return;
        // FlowType: right after a cleanup, backspace puts back what was said.
        if (mDictation != null && Constants.CODE_DELETE == event.mKeyCode && !event.isKeyRepeat()
                && mDictation.undo()) {
            return;
        }
        if (Constants.CODE_DELETE != event.mKeyCode && !leavesTextAlone(event.mKeyCode)) {
            dropPasteOffer();
        }
        // FlowType: typing ends dictation, keeping what was said.
        if (mDictation != null) {
            if (Constants.CODE_ENTER == event.mCodePoint) {
                // A new line, or sending: voice mode stays, and "delete that" still reaches the last dictation.
                mDictation.onEnter();
            } else if (Constants.CODE_DELETE == event.mKeyCode) {
                // Tidying up: voice mode stays, to go on dictating.
                mDictation.pause();
            } else if (Constants.CODE_EMOJI == event.mKeyCode
                    || !leavesTextAlone(event.mKeyCode)) {
                mDictation.interrupt(); // the emoji panel would hide that it is listening
            }
        }
        final InputTransaction completeInputTransaction =
                mInputLogic.onCodeInput(mSettings.getCurrent(), event,
                        mKeyboardSwitcher.getKeyboardShiftMode(),
                        mKeyboardSwitcher.getCurrentKeyboardScriptId(), mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    // A helper method to split the code point and the key code. Ultimately, they should not be
    // squashed into the same variable, and this method should be removed.
    // public for testing, as we don't want to copy the same logic into test code
    @Nonnull
    public static Event createSoftwareKeypressEvent(final int keyCodeOrCodePoint, final int keyX,
             final int keyY, final boolean isKeyRepeat) {
        final int keyCode;
        final int codePoint;
        if (keyCodeOrCodePoint <= 0) {
            keyCode = keyCodeOrCodePoint;
            codePoint = Event.NOT_A_CODE_POINT;
        } else {
            keyCode = Event.NOT_A_KEY_CODE;
            codePoint = keyCodeOrCodePoint;
        }
        return Event.createSoftwareKeypressEvent(codePoint, keyCode, keyX, keyY, isKeyRepeat);
    }

    // Called from PointerTracker through the KeyboardActionListener interface
    @Override
    public void onTextInput(final String rawText) {
        // FlowType: keys that type more than one character, while searching for emoji.
        if (isSearchingEmoji()) {
            mEmojiSearch.type(rawText);
            return;
        }
        commitText(rawText);
    }

    private void commitText(final String rawText) {
        dropPasteOffer();
        if (mDictation != null) mDictation.interrupt();
        // TODO: have the keyboard pass the correct key code when we need it.
        final Event event = Event.createSoftwareTextEvent(rawText, Constants.CODE_OUTPUT_TEXT);
        final InputTransaction completeInputTransaction =
                mInputLogic.onTextInput(mSettings.getCurrent(), event,
                        mKeyboardSwitcher.getKeyboardShiftMode(), mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    @Override
    public void onStartBatchInput() {
        dropPasteOffer();
        if (mDictation != null) mDictation.interrupt();
        mInputLogic.onStartBatchInput(mSettings.getCurrent(), mKeyboardSwitcher, mHandler);
        mGestureConsumer.onGestureStarted(
                mRichImm.getCurrentSubtypeLocale(),
                mKeyboardSwitcher.getKeyboard());
    }

    @Override
    public void onUpdateBatchInput(final InputPointers batchPointers) {
        mInputLogic.onUpdateBatchInput(batchPointers);
    }

    // FlowType: the swipe practice screen's prompt for the current field, or null (SwipeRecorder).
    private String[] mSwipePracticePrompt;
    // FlowType: saves taps on the typing practice screen (debug builds only), else null.
    private dev.flowtype.ime.TapRecorder mTapPractice;
    // FlowType: learns from the taps of the tune-up on the Typing page, else null.
    private dev.flowtype.ime.TapTuning mTapTuning;

    @Override
    public void onEndBatchInput(final InputPointers batchPointers) {
        // FlowType: swipes on its own practice screen are saved for tuning (debug builds only).
        dev.flowtype.ime.SwipeRecorder.record(this, mSwipePracticePrompt,
                mKeyboardSwitcher.getKeyboard(), batchPointers);
        mInputLogic.onEndBatchInput(batchPointers);
        mGestureConsumer.onGestureCompleted(batchPointers);
    }

    @Override
    public void onCancelBatchInput() {
        mInputLogic.onCancelBatchInput(mHandler);
        mGestureConsumer.onGestureCanceled();
    }

    /**
     * To be called after the InputLogic has gotten a chance to act on the suggested words by the
     * IME for the full gesture, possibly updating the TextView to reflect the first suggestion.
     * <p>
     * This method must be run on the UI Thread.
     * @param suggestedWords suggested words by the IME for the full gesture.
     */
    public void onTailBatchInputResultShown(final SuggestedWords suggestedWords) {
        mGestureConsumer.onImeSuggestionsProcessed(suggestedWords,
                mInputLogic.getComposingStart(), mInputLogic.getComposingLength(),
                mDictionaryFacilitator);
    }

    // This method must run on the UI Thread.
    void showGesturePreviewAndSuggestionStrip(@Nonnull final SuggestedWords suggestedWords,
            final boolean dismissGestureFloatingPreviewText) {
        showSuggestionStrip(suggestedWords);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        mainKeyboardView.showGestureFloatingPreviewText(suggestedWords,
                dismissGestureFloatingPreviewText /* dismissDelayed */);
    }

    // Called from PointerTracker through the KeyboardActionListener interface
    @Override
    public void onFinishSlidingInput() {
        // User finished sliding input.
        mKeyboardSwitcher.onFinishSlidingInput(getCurrentAutoCapsState(),
                getCurrentRecapitalizeState());
    }

    // Called from PointerTracker through the KeyboardActionListener interface
    @Override
    public void onCancelInput() {
        // User released a finger outside any key
        // Nothing to do so far.
    }

    public boolean hasSuggestionStripView() {
        return null != mSuggestionStripView;
    }

    private void setSuggestedWords(final SuggestedWords suggestedWords) {
        final SettingsValues currentSettingsValues = mSettings.getCurrent();
        mInputLogic.setSuggestedWords(suggestedWords);
        // TODO: Modify this when we support suggestions with hard keyboard
        if (!hasSuggestionStripView()) {
            return;
        }
        if (!onEvaluateInputViewShown()) {
            return;
        }

        final boolean shouldShowImportantNotice =
                ImportantNoticeUtils.shouldShowImportantNotice(this, currentSettingsValues);
        final boolean shouldShowSuggestionCandidates =
                currentSettingsValues.mInputAttributes.mShouldShowSuggestions
                && currentSettingsValues.isSuggestionsEnabledPerUserSettings();
        final boolean offersCorrection = isCorrectionOffered(); // Futhok
        final boolean shouldShowSuggestionsStripUnlessPassword = shouldShowImportantNotice
                || currentSettingsValues.mShowsVoiceInputKey
                || shouldShowSuggestionCandidates
                || currentSettingsValues.isApplicationSpecifiedCompletionsOn()
                // FlowType: with suggestions turned off, the clipboard key still needs its place.
                || mClipboardOpensBar
                || offersCorrection
                || isTranslatorOpen()
                || ((mClipboardOffered || mTranslatorOffered)
                        && currentSettingsValues.mInputAttributes.mShouldShowSuggestions);
        // FlowType: keys of the keyboard that the user put in the bar are needed in every field.
        final boolean shouldShowSuggestionsStrip = mSuggestionStripView.holdsKeys()
                || shouldShowSuggestionsStripUnlessPassword
                        && !currentSettingsValues.mInputAttributes.mIsPasswordField;
        updateOfferedKeys();
        mSuggestionStripView.updateVisibility(shouldShowSuggestionsStrip, isFullscreenMode());
        if (!shouldShowSuggestionsStrip) {
            return;
        }

        final boolean isEmptyApplicationSpecifiedCompletions =
                currentSettingsValues.isApplicationSpecifiedCompletionsOn()
                && suggestedWords.isEmpty();
        final boolean noSuggestionsFromDictionaries = suggestedWords.isEmpty()
                || suggestedWords.isPunctuationSuggestions()
                || isEmptyApplicationSpecifiedCompletions;
        final boolean isBeginningOfSentencePrediction = (suggestedWords.mInputStyle
                == SuggestedWords.INPUT_STYLE_BEGINNING_OF_SENTENCE_PREDICTION);
        // Futhok: the autocorrect button is there whenever the field has no suggestions at all, and
        // otherwise while it is empty, so that it never gets in the way of the words.
        if (offersCorrection && (noSuggestionsFromDictionaries || isBeginningOfSentencePrediction)
                && (!shouldShowSuggestionCandidates || android.text.TextUtils.isEmpty(
                        mInputLogic.mConnection.getTextBeforeCursor(1, 0)))) {
            mSuggestionStripView.setSuggestions(SuggestedWords.getEmptyInstance(),
                    mRichImm.getCurrentSubtype().isRtlSubtype());
            if (mPasteOffer != null) mSuggestionStripView.offerPaste(mPasteOffer);
            mSuggestionStripView.offerCorrection(isCorrectionOn(), mPasteOffer != null);
            return;
        }
        final boolean noSuggestionsToOverrideImportantNotice = noSuggestionsFromDictionaries
                || isBeginningOfSentencePrediction;
        if (shouldShowImportantNotice && noSuggestionsToOverrideImportantNotice) {
            if (mSuggestionStripView.maybeShowImportantNoticeTitle()) {
                return;
            }
        }

        if (currentSettingsValues.isSuggestionsEnabledPerUserSettings()
                || currentSettingsValues.isApplicationSpecifiedCompletionsOn()
                // We should clear the contextual strip if there is no suggestion from dictionaries.
                || noSuggestionsFromDictionaries) {
            mSuggestionStripView.setSuggestions(suggestedWords,
                    mRichImm.getCurrentSubtype().isRtlSubtype());
            if (mPasteOffer != null) mSuggestionStripView.offerPaste(mPasteOffer);
            if (shouldShowSuggestionCandidates && !suggestedWords.isPunctuationSuggestions()
                    && !currentSettingsValues.isApplicationSpecifiedCompletionsOn()) {
                final String emoji = emojiForLastWord();
                if (emoji != null) mSuggestionStripView.suggestEmoji(emoji);
            }
        }
    }

    /** FlowType: the emoji for the word the cursor is right after, or after its space, or null. */
    private String emojiForLastWord() {
        final android.content.SharedPreferences prefs = dev.flowtype.ime.FlowPrefs.get(this);
        final dev.flowtype.ime.EmojiIndex index = dev.flowtype.ime.EmojiIndex.ifRead();
        if (index == null || !prefs.getBoolean(dev.flowtype.ime.EmojiSuggestion.PREF, true)
                || mInputLogic.mConnection.hasSelection()) {
            return null;
        }
        final String word = dev.flowtype.ime.EmojiSuggestion.lastWord(
                mInputLogic.mConnection.getTextBeforeCursor(
                        dev.flowtype.ime.EmojiSuggestion.CONTEXT, 0));
        if (word == null || mInputLogic.mConnection.isCursorFollowedByWordCharacter(
                mSettings.getCurrent().mSpacingAndPunctuations)) {
            return null;
        }
        final dev.flowtype.ime.EmojiSet.Emoji emoji = index.search.suggest(word);
        return emoji == null ? null
                : new dev.flowtype.ime.EmojiChoices(prefs).inChosenTone(emoji);
    }

    /** FlowType: adds [emoji] after the word, which stays as typed. One backspace takes it away. */
    @Override
    public void pickSuggestedEmoji(final String emoji) {
        if (mDictation != null) mDictation.interrupt();
        mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        final int before = mInputLogic.mConnection.getCodePointBeforeCursor();
        mInputLogic.afterEmoji(); // any space owed after a swiped word is the one added here
        commitText(before == Constants.NOT_A_CODE || Character.isWhitespace(before)
                ? emoji : " " + emoji);
        mInputLogic.afterDictatedText(); // the next word gets a space before it
        if (mayRememberEmoji()) {
            new dev.flowtype.ime.EmojiChoices(dev.flowtype.ime.FlowPrefs.get(this)).used(emoji);
        }
    }

    // TODO[IL]: Move this out of LatinIME.
    public void getSuggestedWords(final int inputStyle, final int sequenceNumber,
            final OnGetSuggestedWordsCallback callback) {
        final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        if (keyboard == null) {
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            return;
        }
        mInputLogic.getSuggestedWords(mSettings.getCurrent(), keyboard,
                mKeyboardSwitcher.getKeyboardShiftMode(), inputStyle, sequenceNumber, callback);
    }

    @Override
    public void showSuggestionStrip(final SuggestedWords suggestedWords) {
        if (suggestedWords.isEmpty()) {
            setNeutralSuggestionStrip();
        } else {
            setSuggestedWords(suggestedWords);
        }
        // Cache the auto-correction in accessibility code so we can speak it if the user
        // touches a key that will insert it.
        AccessibilityUtils.getInstance().setAutoCorrection(suggestedWords);
    }

    // Called from {@link SuggestionStripView} through the {@link SuggestionStripView#Listener}
    // interface
    @Override
    public void pickSuggestionManually(final SuggestedWordInfo suggestionInfo) {
        if (mDictation != null) mDictation.interrupt();
        final InputTransaction completeInputTransaction = mInputLogic.onPickSuggestionManually(
                mSettings.getCurrent(), suggestionInfo,
                mKeyboardSwitcher.getKeyboardShiftMode(),
                mKeyboardSwitcher.getCurrentKeyboardScriptId(),
                mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
    }

    // FlowType: a mic key among the keys of the keyboard: its touches go where the bar's go.
    private final MainKeyboardView.FlowMicKey mMicKeyAmongTheKeys =
            new MainKeyboardView.FlowMicKey() {
        @Override
        public boolean takesTouches() {
            return mDictation != null && hasSuggestionStripView()
                    && !dev.flowtype.ime.ScreenReader.isOn(LatinIME.this);
        }

        @Override
        public void down(final float x, final float y) {
            if (hasSuggestionStripView()) mSuggestionStripView.micKeyDown(x, y);
        }

        @Override
        public void move(final float x, final float y) {
            if (hasSuggestionStripView()) mSuggestionStripView.micKeyMove(x, y);
        }

        @Override
        public void up(final boolean up) {
            if (hasSuggestionStripView()) mSuggestionStripView.micKeyUp(up);
        }
    };

    // FlowType: the mic key: a finger on it, and held until voice mode opens or closes.
    @Override
    public void onVoicePress() {
        if (mDictation != null) mDictation.onPress();
    }

    @Override
    public void onVoiceHold() {
        // What is said goes where typing goes: the app's field or the translator's box.
        dropPasteOffer();
        if (mDictation != null) mDictation.onHold(dictationField(getCurrentInputEditorInfo()));
    }

    // FlowType: push to talk (dev.flowtype.ime.Dictation.PREF_PUSH_TO_TALK).
    @Override
    public void onVoiceLetGo() {
        if (mDictation != null) mDictation.onLetGo(dictationField(getCurrentInputEditorInfo()));
    }

    @Override
    public void onVoiceAgain() {
        dropPasteOffer();
        if (mDictation != null) mDictation.onHoldAgain(dictationField(getCurrentInputEditorInfo()));
    }

    // FlowType: a tap on the strip's Apply as edit button.
    @Override
    public void applyDictationEdit() {
        if (mDictation != null) mDictation.applyEdit();
    }

    // FlowType: a tap on the strip's undo chip.
    @Override
    public void undoDictationCleanup() {
        if (mDictation != null) mDictation.undo();
    }

    // This will show either an empty suggestion strip (if prediction is enabled) or
    // punctuation suggestions (if it's disabled).
    @Override
    public void setNeutralSuggestionStrip() {
        final SettingsValues currentSettings = mSettings.getCurrent();
        final SuggestedWords neutralSuggestions = currentSettings.mBigramPredictionEnabled
                ? SuggestedWords.getEmptyInstance()
                : currentSettings.mSpacingAndPunctuations.mSuggestPuncList;
        setSuggestedWords(neutralSuggestions);
    }

    // Outside LatinIME, only used by the {@link InputTestsBase} test suite.
    @UsedForTesting
    void loadKeyboard() {
        // Since we are switching languages, the most urgent thing is to let the keyboard graphics
        // update. LoadKeyboard does that, but we need to wait for buffer flip for it to be on
        // the screen. Anything we do right now will delay this, so wait until the next frame
        // before we do the rest, like reopening dictionaries and updating suggestions. So we
        // post a message.
        mHandler.postReopenDictionaries();
        loadSettings();
        if (mKeyboardSwitcher.getMainKeyboardView() != null) {
            // Reload keyboard because the current language has been changed.
            mKeyboardSwitcher.loadKeyboard(getCurrentInputEditorInfo(), mSettings.getCurrent(),
                    getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        }
    }

    /**
     * After an input transaction has been executed, some state must be updated. This includes
     * the shift state of the keyboard and suggestions. This method looks at the finished
     * inputTransaction to find out what is necessary and updates the state accordingly.
     * @param inputTransaction The transaction that has been executed.
     */
    private void updateStateAfterInputTransaction(final InputTransaction inputTransaction) {
        switch (inputTransaction.getRequiredShiftUpdate()) {
        case InputTransaction.SHIFT_UPDATE_LATER:
            mHandler.postUpdateShiftState();
            break;
        case InputTransaction.SHIFT_UPDATE_NOW:
            mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
            break;
        default: // SHIFT_NO_UPDATE
        }
        if (inputTransaction.requiresUpdateSuggestions()) {
            final int inputStyle;
            if (inputTransaction.mEvent.isSuggestionStripPress()) {
                // Suggestion strip press: no input.
                inputStyle = SuggestedWords.INPUT_STYLE_NONE;
            } else if (inputTransaction.mEvent.isGesture()) {
                inputStyle = SuggestedWords.INPUT_STYLE_TAIL_BATCH;
            } else {
                inputStyle = SuggestedWords.INPUT_STYLE_TYPING;
            }
            mHandler.postUpdateSuggestionStrip(inputStyle);
        }
        if (inputTransaction.didAffectContents()) {
            mSubtypeState.setCurrentSubtypeHasBeenUsed();
        }
    }

    private void hapticAndAudioFeedback(final int code, final int repeatCount) {
        final MainKeyboardView keyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (keyboardView != null && keyboardView.isInDraggingFinger()) {
            // No need to feedback while finger is dragging.
            return;
        }
        // FlowType: a tick for every deletion while Backspace is held; the sound below skips some.
        AudioAndHapticFeedbackManager.getInstance().performDeleteTickHapticFeedback(code,
                repeatCount, mInputLogic.mConnection.canDeleteCharacters(), keyboardView);
        if (repeatCount > 0) {
            if (code == Constants.CODE_DELETE && !mInputLogic.mConnection.canDeleteCharacters()) {
                // No need to feedback when repeat delete key will have no effect.
                return;
            }
            // TODO: Use event time that the last feedback has been generated instead of relying on
            // a repeat count to thin out feedback.
            if (repeatCount % PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT == 0) {
                return;
            }
        }
        final AudioAndHapticFeedbackManager feedbackManager =
                AudioAndHapticFeedbackManager.getInstance();
        if (repeatCount == 0) {
            // TODO: Reconsider how to perform haptic feedback when repeating key.
            feedbackManager.performHapticFeedback(keyboardView);
        }
        feedbackManager.performAudioFeedback(code);
    }

    // FlowType: the spacebar swipe or trackpad moves the cursor, with a tick for each step.
    @Override
    public void onMoveCursor(final int chars, final int lines) {
        if (isSearchingEmoji()) return; // the app's cursor is not what is being typed at
        if (lines != 0) mCloseUpPendingLines = lines;
        if (mInputLogic.moveCursorWithArrowKeys(chars, lines)) {
            AudioAndHapticFeedbackManager.getInstance().performCursorTickHapticFeedback();
        }
    }

    // FlowType: the cursor close-up in the suggestion row, while a swipe or the trackpad lasts.
    private boolean mCursorControlActive;
    private int mCloseUpPendingLines;

    @Override
    public void onCursorControl(final boolean active) {
        if (active == mCursorControlActive || (active && isSearchingEmoji())) return;
        mCursorControlActive = active;
        mCloseUpPendingLines = 0;
        if (active) {
            updateCursorCloseUp(0, 0);
        } else if (hasSuggestionStripView()) {
            mSuggestionStripView.showCursorCloseUp(null, 0, 0);
        }
    }

    /** Draws the text around the cursor; nothing in a password field. Never kept or logged. */
    private void updateCursorCloseUp(final int movedChars, final int movedLines) {
        if (!mCursorControlActive || !hasSuggestionStripView()) return;
        if (mSettings.getCurrent().mInputAttributes.mIsPasswordField) return;
        // Straight from the editor, both sides: LatinIME's cache of the text before the cursor
        // can still be a step behind while it re-reads the word the cursor landed in.
        final android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        final int n = dev.flowtype.ime.CursorCloseUp.CONTEXT_CHARS + 1;
        mSuggestionStripView.showCursorCloseUp(dev.flowtype.ime.CursorCloseUp.of(
                ic.getTextBeforeCursor(n, 0), ic.getTextAfterCursor(n, 0)),
                movedChars, movedLines);
    }

    // FlowType: a firm click when the keyboard turns into a trackpad.
    @Override
    public void onStartCursorTrackpad() {
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(
                mKeyboardSwitcher.getMainKeyboardView());
    }

    // Callback of the {@link KeyboardActionListener}. This is called when a key is depressed;
    // release matching call is {@link #onReleaseKey(int,boolean)} below.
    @Override
    public void onPressKey(final int primaryCode, final int repeatCount,
            final boolean isSinglePointer) {
        mKeyboardSwitcher.onPressKey(primaryCode, isSinglePointer, getCurrentAutoCapsState(),
                getCurrentRecapitalizeState());
        hapticAndAudioFeedback(primaryCode, repeatCount);
    }

    // Callback of the {@link KeyboardActionListener}. This is called when a key is released;
    // press matching call is {@link #onPressKey(int,int,boolean)} above.
    @Override
    public void onReleaseKey(final int primaryCode, final boolean withSliding) {
        mKeyboardSwitcher.onReleaseKey(primaryCode, withSliding, getCurrentAutoCapsState(),
                getCurrentRecapitalizeState());
        // FlowType: the key comes back up with a light tick, unless the finger slid off it.
        final MainKeyboardView keyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (!withSliding && (keyboardView == null || !keyboardView.isInDraggingFinger())) {
            AudioAndHapticFeedbackManager.getInstance().performReleaseHapticFeedback();
        }
    }

    private HardwareEventDecoder getHardwareKeyEventDecoder(final int deviceId) {
        final HardwareEventDecoder decoder = mHardwareEventDecoders.get(deviceId);
        if (null != decoder) return decoder;
        // TODO: create the decoder according to the specification
        final HardwareEventDecoder newDecoder = new HardwareKeyboardEventDecoder(deviceId);
        mHardwareEventDecoders.put(deviceId, newDecoder);
        return newDecoder;
    }

    // Hooks for hardware keyboard
    @Override
    public boolean onKeyDown(final int keyCode, final KeyEvent keyEvent) {
        if (mEmojiAltPhysicalKeyDetector == null) {
            mEmojiAltPhysicalKeyDetector = new EmojiAltPhysicalKeyDetector(
                    getApplicationContext().getResources());
        }
        mEmojiAltPhysicalKeyDetector.onKeyDown(keyEvent);
        if (!ProductionFlags.IS_HARDWARE_KEYBOARD_SUPPORTED) {
            return super.onKeyDown(keyCode, keyEvent);
        }
        final Event event = getHardwareKeyEventDecoder(
                keyEvent.getDeviceId()).decodeHardwareKey(keyEvent);
        // If the event is not handled by LatinIME, we just pass it to the parent implementation.
        // If it's handled, we return true because we did handle it.
        if (event.isHandled()) {
            mInputLogic.onCodeInput(mSettings.getCurrent(), event,
                    mKeyboardSwitcher.getKeyboardShiftMode(),
                    // TODO: this is not necessarily correct for a hardware keyboard right now
                    mKeyboardSwitcher.getCurrentKeyboardScriptId(),
                    mHandler);
            return true;
        }
        return super.onKeyDown(keyCode, keyEvent);
    }

    @Override
    public boolean onKeyUp(final int keyCode, final KeyEvent keyEvent) {
        if (mEmojiAltPhysicalKeyDetector == null) {
            mEmojiAltPhysicalKeyDetector = new EmojiAltPhysicalKeyDetector(
                    getApplicationContext().getResources());
        }
        mEmojiAltPhysicalKeyDetector.onKeyUp(keyEvent);
        if (!ProductionFlags.IS_HARDWARE_KEYBOARD_SUPPORTED) {
            return super.onKeyUp(keyCode, keyEvent);
        }
        final long keyIdentifier = keyEvent.getDeviceId() << 32 + keyEvent.getKeyCode();
        if (mInputLogic.mCurrentlyPressedHardwareKeys.remove(keyIdentifier)) {
            return true;
        }
        return super.onKeyUp(keyCode, keyEvent);
    }

    // onKeyDown and onKeyUp are the main events we are interested in. There are two more events
    // related to handling of hardware key events that we may want to implement in the future:
    // boolean onKeyLongPress(final int keyCode, final KeyEvent event);
    // boolean onKeyMultiple(final int keyCode, final int count, final KeyEvent event);

    // receive ringer mode change.
    private final BroadcastReceiver mRingerModeChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            final String action = intent.getAction();
            if (action.equals(AudioManager.RINGER_MODE_CHANGED_ACTION)) {
                AudioAndHapticFeedbackManager.getInstance().onRingerModeChanged();
            }
        }
    };

    /**
     * Starts {@link android.app.Activity} on the same display where the IME is shown.
     *
     * @param intent {@link Intent} to be used to start {@link android.app.Activity}.
     */
    private void startActivityOnTheSameDisplay(Intent intent) {
        // Note that WindowManager#getDefaultDisplay() returns the display ID associated with the
        // Context from which the WindowManager instance was obtained. Therefore the following code
        // returns the display ID for the window where the IME is shown.
        final int currentDisplayId = ((WindowManager) getSystemService(Context.WINDOW_SERVICE))
                .getDefaultDisplay().getDisplayId();

        startActivity(intent,
                ActivityOptions.makeBasic().setLaunchDisplayId(currentDisplayId).toBundle());
    }

    void launchSettings(final String extraEntryValue) {
        launchSettings(extraEntryValue, false);
    }

    // Futhok: [report] opens the settings on Report a Problem.
    void launchSettings(final String extraEntryValue, final boolean report) {
        mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        requestHideSelf(0);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        final Intent intent = new Intent();
        // FlowType: open FlowType's settings, not upstream's.
        intent.setClassName(LatinIME.this, dev.flowtype.ime.FlowSettings.ACTIVITY);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra(SettingsActivity.EXTRA_SHOW_HOME_AS_UP, false);
        intent.putExtra(SettingsActivity.EXTRA_ENTRY_KEY, extraEntryValue);
        intent.putExtra(dev.flowtype.ime.FlowSettings.EXTRA_REPORT, report);
        startActivityOnTheSameDisplay(intent);
    }

    private void showSubtypeSelectorAndSettings() {
        final CharSequence title = getString(R.string.english_ime_input_options);
        // TODO: Should use new string "Select active input modes".
        final CharSequence languageSelectionTitle = getString(R.string.language_selection_title);
        final CharSequence[] items = new CharSequence[] {
                languageSelectionTitle,
                getString(ApplicationUtils.getActivityTitleResId(this, SettingsActivity.class))
        };
        final String imeId = mRichImm.getInputMethodIdOfThisIme();
        final OnClickListener listener = new OnClickListener() {
            @Override
            public void onClick(DialogInterface di, int position) {
                di.dismiss();
                switch (position) {
                case 0:
                    final Intent intent = IntentUtils.getInputLanguageSelectionIntent(
                            imeId,
                            Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    intent.putExtra(Intent.EXTRA_TITLE, languageSelectionTitle);
                    startActivityOnTheSameDisplay(intent);
                    break;
                case 1:
                    launchSettings(SettingsActivity.EXTRA_ENTRY_VALUE_LONG_PRESS_COMMA);
                    break;
                }
            }
        };
        final AlertDialog.Builder builder = new AlertDialog.Builder(
                DialogUtils.getPlatformDialogThemeContext(this));
        builder.setItems(items, listener).setTitle(title);
        final AlertDialog dialog = builder.create();
        dialog.setCancelable(true /* cancelable */);
        dialog.setCanceledOnTouchOutside(true /* cancelable */);
        showOptionDialog(dialog);
    }

    // TODO: Move this method out of {@link LatinIME}.
    private void showOptionDialog(final AlertDialog dialog) {
        final IBinder windowToken = mKeyboardSwitcher.getMainKeyboardView().getWindowToken();
        if (windowToken == null) {
            return;
        }

        final Window window = dialog.getWindow();
        final WindowManager.LayoutParams lp = window.getAttributes();
        lp.token = windowToken;
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
        window.setAttributes(lp);
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);

        mOptionsDialog = dialog;
        dialog.show();
    }

    @UsedForTesting
    SuggestedWords getSuggestedWordsForTest() {
        // You may not use this method for anything else than debug
        return DebugFlags.DEBUG_ENABLED ? mInputLogic.mSuggestedWords : null;
    }

    // DO NOT USE THIS for any other purpose than testing. This is information private to LatinIME.
    @UsedForTesting
    void waitForLoadingDictionaries(final long timeout, final TimeUnit unit)
            throws InterruptedException {
        mDictionaryFacilitator.waitForLoadingDictionariesForTesting(timeout, unit);
    }

    // DO NOT USE THIS for any other purpose than testing. This can break the keyboard badly.
    @UsedForTesting
    void replaceDictionariesForTest(final Locale locale) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        mDictionaryFacilitator.resetDictionaries(this, locale,
            settingsValues.mUseContactsDict, settingsValues.mUsePersonalizedDicts,
            false /* forceReloadMainDictionary */,
            settingsValues.mAccount, "", /* dictionaryNamePrefix */
            this /* DictionaryInitializationListener */);
    }

    // DO NOT USE THIS for any other purpose than testing.
    @UsedForTesting
    void clearPersonalizedDictionariesForTest() {
        mDictionaryFacilitator.clearUserHistoryDictionary(this);
    }

    @UsedForTesting
    List<InputMethodSubtype> getEnabledSubtypesForTest() {
        return (mRichImm != null) ? mRichImm.getMyEnabledInputMethodSubtypeList(
                true /* allowsImplicitlySelectedSubtypes */) : new ArrayList<InputMethodSubtype>();
    }

    public void dumpDictionaryForDebug(final String dictName) {
        if (!mDictionaryFacilitator.isActive()) {
            resetDictionaryFacilitatorIfNecessary();
        }
        mDictionaryFacilitator.dumpDictionaryForDebug(dictName);
    }

    public void debugDumpStateAndCrashWithException(final String context) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        final StringBuilder s = new StringBuilder(settingsValues.toString());
        s.append("\nAttributes : ").append(settingsValues.mInputAttributes)
                .append("\nContext : ").append(context);
        throw new RuntimeException(s.toString());
    }

    @Override
    protected void dump(final FileDescriptor fd, final PrintWriter fout, final String[] args) {
        super.dump(fd, fout, args);

        final Printer p = new PrintWriterPrinter(fout);
        p.println("LatinIME state :");
        p.println("  VersionCode = " + ApplicationUtils.getVersionCode(this));
        p.println("  VersionName = " + ApplicationUtils.getVersionName(this));
        final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        final int keyboardMode = keyboard != null ? keyboard.mId.mMode : -1;
        p.println("  Keyboard mode = " + keyboardMode);
        final SettingsValues settingsValues = mSettings.getCurrent();
        p.println(settingsValues.dump());
        p.println(mDictionaryFacilitator.dump(this /* context */));
        // TODO: Dump all settings values
    }

    public boolean shouldSwitchToOtherInputMethods() {
        // TODO: Revisit here to reorganize the settings. Probably we can/should use different
        // strategy once the implementation of
        // {@link InputMethodManager#shouldOfferSwitchingToNextInputMethod} is defined well.
        final boolean fallbackValue = mSettings.getCurrent().mIncludesOtherImesInLanguageSwitchList;
        final IBinder token = getWindow().getWindow().getAttributes().token;
        if (token == null) {
            return fallbackValue;
        }
        return mRichImm.shouldOfferSwitchingToNextInputMethod(token, fallbackValue);
    }

    public boolean shouldShowLanguageSwitchKey() {
        // TODO: Revisit here to reorganize the settings. Probably we can/should use different
        // strategy once the implementation of
        // {@link InputMethodManager#shouldOfferSwitchingToNextInputMethod} is defined well.
        final boolean fallbackValue = mSettings.getCurrent().isLanguageSwitchKeyEnabled();
        final IBinder token = getWindow().getWindow().getAttributes().token;
        if (token == null) {
            return fallbackValue;
        }
        return mRichImm.shouldOfferSwitchingToNextInputMethod(token, fallbackValue);
    }

    private void setNavigationBarVisibility(final boolean visible) {
        if (BuildCompatUtils.EFFECTIVE_SDK_INT > Build.VERSION_CODES.M) {
            // For N and later, IMEs can specify Color.TRANSPARENT to make the navigation bar
            // transparent.  For other colors the system uses the default color.
            getWindow().getWindow().setNavigationBarColor(
                    visible ? Color.BLACK : Color.TRANSPARENT);
        }
    }
}
