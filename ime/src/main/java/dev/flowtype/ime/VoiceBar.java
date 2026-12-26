package dev.flowtype.ime;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.android.inputmethod.latin.R;

/**
 * Voice mode's look (docs/STYLE.md): holding the mic key makes an accent circle grow out of it until
 * it fills the suggestion bar; holding again takes it back. While listening, ripples run out of the
 * mic, as strong as the voice was when each left it. While text is being made or cleaned they are
 * steady. With the microphone off and nothing to do, nothing moves.
 *
 * <p>The hold is timed by the clock, not by an animator: with Android's animations turned off an
 * animator would finish at once, and the hold is there to prevent accidents.
 */
public final class VoiceBar extends View {
    public interface Listener {
        /** A finger went down on the key: a dictation may follow. */
        void onVoicePress();
        /** The circle has filled the bar, or is gone: enter or leave voice mode. */
        void onVoiceHold();
        /** Push to talk: the key that was held to talk was let go. */
        void onVoiceLetGo();
        /** Push to talk: the key went down again while the bar was still open. */
        void onVoiceAgain();
        /** A tap while in voice mode: start or stop listening. */
        void onVoiceTap();
        /** A click down (true) or up. */
        void onVoiceClick(boolean down);
        /** The circle now covers the mic key, or no longer does. */
        void onKeyCovered(boolean covered);
        /** How full the bar is, from 0 to 1, each time that changes. */
        void onVoiceFilled(float filled);
    }

    /** How long to hold the key, on either screen. */
    static final long HOLD_MS = 300;
    /** In voice mode a tap is common, so the circle waits this long before it starts to shrink. */
    static final long TAP_MS = 120;
    /** Let go before this, it was a tap; between this and the end of the hold, a change of mind. */
    static final long TAP_UP_MS = 360;
    /** How long the circle takes back to rest after an early release or a change by the keyboard. */
    private static final long SETTLE_MS = 180;
    public static final long HINT_MS = 1_600;
    private static final int BANDS = 40;
    private static final long BAND_MS = 60;
    private static final float CIRCLE_DP = 16;

    private final float mDp = getResources().getDisplayMetrics().density;
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRipple = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mVoice = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] mColors = new int[BANDS + 1];
    private final float[] mStops = new float[BANDS + 1];
    private final Paint mCircle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mPlainText;
    private final int mOnAccent;
    private Listener mListener;

    private boolean mOpen;
    /** The key is held while talking, not tapped to start and stop ({@link Dictation#MIC_TALK}). */
    private boolean mPush;
    /** A tap opens voice mode, not a hold ({@link Dictation#MIC_TAP}). */
    private boolean mTap;
    /** The finger that is down opens voice mode when it comes up. */
    private boolean mOpensOnUp;
    /** Push to talk: the finger that is down is the one being talked under. */
    private boolean mTalking;
    private Dictation.State mState = Dictation.State.IDLE;
    private boolean mCovered;

    /** 0 is just the mic key, 1 the whole bar. */
    private float mFilled;
    private float mSettleFrom;
    private long mSettleAt = -1;
    private long mPressAt = -1;
    private boolean mHeld;
    private float mPressX, mPressY;
    private long mHintAt = -1;
    private boolean mKeyCovered;
    private float mTold = 0;
    private float mLowered;

    /** The voice's strength in steps of BAND_MS, newest at mBand. */
    private final float[] mBands = new float[BANDS];
    private int mBand;
    private long mBandAt;
    private float mLevel;

    private final Runnable mHoldDone = this::onHoldDone;
    private final Runnable mHintDone = () -> {
        mHintAt = -1;
        invalidate();
    };

    public VoiceBar(final Context context, final int plainText) {
        super(context);
        mFill.setColor(KeyboardStyle.accentColor(context));
        mRipple.setStyle(Paint.Style.STROKE);
        mOnAccent = KeyboardStyle.onAccentColor(context);
        mRipple.setColor(mOnAccent);
        mCircle.setColor(0x40000000);
        mPlainText = plainText;
        mText.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
        mText.setTextAlign(Paint.Align.CENTER);
    }

    public void setListener(final Listener listener) {
        mListener = listener;
    }

    /** What the key does ({@link Dictation#PREF_MIC_KEY}), in the bar and among the keys. */
    public void setMicKey(final String micKey) {
        mPush = Dictation.MIC_TALK.equals(micKey);
        mTap = Dictation.MIC_TAP.equals(micKey);
    }

    /** What a finger going down on the key begins. */
    enum Press { HOLD, TALK_AGAIN, OPEN_ON_UP }

    static Press press(final String micKey, final boolean open) {
        if (open) return Dictation.MIC_TALK.equals(micKey) ? Press.TALK_AGAIN : Press.HOLD;
        return Dictation.MIC_TAP.equals(micKey) ? Press.OPEN_ON_UP : Press.HOLD;
    }

    private String micKey() {
        return mPush ? Dictation.MIC_TALK : mTap ? Dictation.MIC_TAP : Dictation.MIC_HOLD;
    }

    public boolean isOpen() {
        return mOpen;
    }

    /** Voice mode was entered or left; the circle follows if a hold has not brought it there. */
    public void setOpen(final boolean open) {
        if (open == mOpen) return;
        mOpen = open;
        if (mPressAt < 0 || mHeld) settle();
    }

    public void setState(final Dictation.State state, final float level) {
        if (state != mState && state == Dictation.State.LISTENING) {
            java.util.Arrays.fill(mBands, 0);
            mBandAt = SystemClock.uptimeMillis();
        }
        mState = state;
        mLevel = level;
        invalidate();
    }

    /** How far down the strip's contents are while the bar is empty, for the hint to line up. */
    public void setLowered(final float px) {
        mLowered = px;
    }

    /** Something else is written on the bar, such as the undo chip. */
    public void setCovered(final boolean covered) {
        mCovered = covered;
        invalidate();
    }

    /** The mic key's touches. */
    public boolean onKeyTouch(final MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                keyDown(e.getRawX(), e.getRawY());
                return true;
            case MotionEvent.ACTION_MOVE:
                keyMove(e.getRawX(), e.getRawY());
                return true;
            case MotionEvent.ACTION_UP:
                keyUp(true);
                return true;
            case MotionEvent.ACTION_CANCEL:
                keyUp(false);
                return true;
            default:
                return true;
        }
    }

    /**
     * A finger went down on the mic key: the one in the bar, or one among the keys of the
     * keyboard, which does the same.
     */
    public void keyDown(final float x, final float y) {
        mPressAt = SystemClock.uptimeMillis();
        mHeld = false;
        mOpensOnUp = false;
        mSettleAt = -1;
        mFilled = mOpen ? 1 : 0;
        mPressX = x;
        mPressY = y;
        mListener.onVoiceClick(true);
        mListener.onVoicePress();
        switch (press(micKey(), mOpen)) {
            case TALK_AGAIN:
                // The last text is still being finished: no second hold, it listens again.
                mHeld = true;
                mTalking = true;
                mListener.onVoiceAgain();
                break;
            case OPEN_ON_UP:
                mHeld = true; // nothing to wait for
                mOpensOnUp = true;
                break;
            default:
                postDelayed(mHoldDone, holdMs(mOpen));
                break;
        }
        invalidate();
    }

    /** The finger moved: far from where it went down, it has let go without meaning anything. */
    public void keyMove(final float x, final float y) {
        if (Math.hypot(x - mPressX, y - mPressY) > 48 * mDp) release(false);
    }

    /** The finger came up ([up]), or its touch was taken away. */
    public void keyUp(final boolean up) {
        release(up);
    }

    static long holdMs(final boolean open) {
        return open ? TAP_MS + HOLD_MS : HOLD_MS;
    }

    /** How full the bar is [heldMs] into a hold. */
    static float filled(final boolean open, final long heldMs) {
        final float part = (heldMs - (open ? TAP_MS : 0)) / (float) HOLD_MS;
        final float p = Math.max(0, Math.min(1, part));
        // Faster and faster, so that it stops at once when it gets there.
        final float eased = p * p;
        return open ? 1 - eased : eased;
    }

    private void onHoldDone() {
        if (mPressAt < 0 || mHeld) return;
        mFilled = mOpen ? 0 : 1;
        mHeld = true;
        final boolean opening = !mOpen;
        mListener.onVoiceClick(false);
        mListener.onVoiceHold();
        mTalking = mPush && opening && mOpen;
        // Without the microphone permission, say, voice mode did not open.
        if (mFilled != (mOpen ? 1 : 0)) settle();
        invalidate();
    }

    private void release(final boolean up) {
        if (mPressAt < 0) return;
        final long held = SystemClock.uptimeMillis() - mPressAt;
        removeCallbacks(mHoldDone);
        mPressAt = -1;
        if (mHeld) {
            if (mOpensOnUp) {
                mOpensOnUp = false;
                mListener.onVoiceClick(false);
                if (up) mListener.onVoiceHold();
            } else if (mTalking) {
                mTalking = false;
                mListener.onVoiceClick(false);
                mListener.onVoiceLetGo();
            }
            return;
        }
        final boolean tap = up && held < TAP_UP_MS;
        settle();
        if (!tap) return;
        if (mOpen) {
            mListener.onVoiceTap();
        } else {
            showHint();
        }
    }

    private void showHint() {
        mHintAt = SystemClock.uptimeMillis();
        removeCallbacks(mHintDone);
        postDelayed(mHintDone, HINT_MS);
        announceForAccessibility(getContext().getString(R.string.flow_voice_hold));
        invalidate();
    }

    public boolean isShowingHint() {
        return mHintAt >= 0;
    }

    private void settle() {
        mSettleFrom = mFilled;
        mSettleAt = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(mHoldDone);
        removeCallbacks(mHintDone);
        mPressAt = -1;
        mHintAt = -1;
        mTalking = false; // the keyboard is closing, which ends the dictation itself
        mOpensOnUp = false;
    }

    /** In voice mode the bar covers the suggestions, so they must not get its touches. */
    @Override
    public boolean onTouchEvent(final MotionEvent e) {
        return mOpen;
    }

    private void step(final long now) {
        if (mPressAt >= 0 && !mHeld) {
            mFilled = filled(mOpen, now - mPressAt);
        } else if (mSettleAt >= 0) {
            final float to = mOpen ? 1 : 0;
            final float p = Math.min(1, (now - mSettleAt) / (float) SETTLE_MS);
            mFilled = mSettleFrom + (to - mSettleFrom) * (1 - (1 - p) * (1 - p));
            if (p >= 1) mSettleAt = -1;
        }
        while (now - mBandAt >= BAND_MS) {
            mBandAt = now - mBandAt > BANDS * BAND_MS ? now : mBandAt + BAND_MS;
            final float before = mBands[mBand];
            mBand = (mBand + 1) % BANDS;
            // Up at once with the voice, down slowly: gentle, not nervous.
            mBands[mBand] = Math.max(mLevel, before * 0.78f);
        }
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        final long now = SystemClock.uptimeMillis();
        step(now);
        if (mTold != mFilled) {
            mTold = mFilled;
            final float filled = mFilled;
            post(() -> mListener.onVoiceFilled(filled)); // not while drawing
        }
        if (mKeyCovered != mFilled > 0.02f) {
            mKeyCovered = !mKeyCovered;
            final boolean covered = mKeyCovered;
            post(() -> mListener.onKeyCovered(covered)); // not while drawing
        }
        final float h = getHeight();
        final float cx = mKeyWidth > 0 ? mKeyCentre : getWidth() - keyWidth() / 2;
        // Around the mic, which starts out lower and rises as the bar fills (SuggestionStripView).
        final float lowered = mLowered * (1 - mFilled);
        final float cy = h / 2 + lowered;
        final float far = (float) Math.hypot(cx, cy);
        if (mFilled > 0) {
            canvas.save();
            canvas.clipRect(0, 0, getWidth(), h + lowered);
            canvas.drawCircle(cx, cy, far * mFilled, mFill);
            if (mFilled >= 1) {
                drawRipples(canvas, cx, cy, far, now);
                canvas.drawCircle(cx, cy, CIRCLE_DP * mDp, mCircle);
                if (!mCovered && words() != 0) drawWords(canvas, words(), mOnAccent);
            }
            canvas.restore();
        } else if (isShowingHint()) {
            canvas.translate(0, mLowered);
            drawWords(canvas, R.string.flow_voice_hold, mPlainText);
        }
        if (isMoving()) postInvalidateOnAnimation();
    }

    /** The mic key's width; it is at the bar's right end unless {@link #setKey} says otherwise. */
    private float keyWidth() {
        return mKeyWidth > 0 ? mKeyWidth
                : getResources().getDimension(R.dimen.config_suggestions_strip_edge_key_width);
    }

    private float mKeyCentre, mKeyWidth;

    /** Where the mic key is: its centre and width. The bar fills from there. */
    public void setKey(final float centre, final float width) {
        if (centre == mKeyCentre && width == mKeyWidth) return;
        mKeyCentre = centre;
        mKeyWidth = width;
        invalidate();
    }

    /** The middle of the room beside the mic key, on its wider side: where the words go. */
    private float wordsCentre() {
        if (mKeyWidth <= 0) return (getWidth() - keyWidth()) / 2;
        final float left = mKeyCentre - mKeyWidth / 2, right = mKeyCentre + mKeyWidth / 2;
        return left >= getWidth() - right ? left / 2 : (right + getWidth()) / 2;
    }

    private boolean isMoving() {
        if (mPressAt >= 0 && !mHeld || mSettleAt >= 0) return true;
        return mFilled >= 1 && ripples(mState) && ValueAnimator.areAnimatorsEnabled();
    }

    /** Whether anything ripples: never while the microphone is off and there is nothing to do. */
    static boolean ripples(final Dictation.State state) {
        return state == Dictation.State.LISTENING || isWorking(state);
    }

    private static boolean isWorking(final Dictation.State state) {
        return state == Dictation.State.STARTING || state == Dictation.State.BUSY;
    }

    private void drawRipples(final Canvas canvas, final float cx, final float cy, final float far,
            final long now) {
        final float start = CIRCLE_DP * mDp;
        final float room = far - start;
        if (!ripples(mState)) return;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            // Nothing travels; the mic's own ring still shows the voice.
            mRipple.setStrokeWidth(3 * mDp);
            mRipple.setAlpha(Math.round(255 * (mState == Dictation.State.LISTENING ? 0.25f + 0.6f * mLevel : 0.3f)));
            canvas.drawCircle(cx, cy, start + 2 * mDp, mRipple);
            return;
        }
        if (mState == Dictation.State.LISTENING) {
            // One gradient from the mic outwards, so the bands run into each other.
            final float moved = (now - mBandAt) / (float) BAND_MS;
            // Nothing behind the mic itself, which has to stay readable.
            mStops[0] = mStops[1] = start / far;
            mColors[0] = mOnAccent & 0x00FFFFFF;
            mColors[1] = white(mBands[mBand], 0);
            for (int i = 0; i < BANDS - 1; i++) {
                final float at = Math.min(1, (i + moved) / (BANDS - 1));
                mStops[i + 2] = (start + at * room) / far;
                mColors[i + 2] = white(mBands[(mBand - i + BANDS) % BANDS], at);
            }
            mVoice.setShader(new RadialGradient(cx, cy, far, mColors, mStops, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, far, mVoice);
        } else {
            final int rings = 3;
            final float phase = (now % 2_400) / 2_400f;
            mRipple.setStrokeWidth(8 * mDp);
            for (int i = 0; i < rings; i++) {
                final float at = (phase + i / (float) rings) % 1;
                mRipple.setAlpha(Math.round(255 * 0.28f * (1 - at)));
                canvas.drawCircle(cx, cy, start + at * room, mRipple);
            }
        }
    }

    /** The voice's [level] in the colour of text on the accent, fading as it gets away from the mic ([at] from 0 to 1). */
    private int white(final float level, final float at) {
        final float alpha = 0.55f * Math.min(1, level) * (1 - at) * (1 - at);
        return Math.round(255 * alpha) << 24 | mOnAccent & 0x00FFFFFF;
    }

    private int words() {
        switch (mState) {
            case LISTENING: return R.string.flow_voice_listening;
            case STARTING: return R.string.flow_voice_starting;
            case BUSY: return R.string.flow_voice_cleaning;
            case ERROR: return R.string.flow_dictation_failed;
            // Push to talk: nothing to tap here, and the bar is about to go.
            default: return mPush ? 0 : R.string.flow_voice_idle;
        }
    }

    private void drawWords(final Canvas canvas, final int words, final int color) {
        mText.setTypeface(KeyboardStyle.typeface(getContext()));
        mText.setColor(color);
        canvas.drawText(getContext().getString(words), wordsCentre(),
                getHeight() / 2f - (mText.ascent() + mText.descent()) / 2, mText);
    }
}
