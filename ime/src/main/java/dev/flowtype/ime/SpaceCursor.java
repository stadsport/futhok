package dev.flowtype.ime;

/**
 * Cursor control from the spacebar, for one finger.
 *
 * <ul>
 *   <li><b>Swipe:</b> a drag that starts on the spacebar and goes sideways moves the cursor one
 *       character for every {@link #SWIPE_STEP_DP} of travel, left or right.
 *   <li><b>Trackpad:</b> holding the spacebar (the keyboard's long-press time) turns the whole
 *       keyboard into a trackpad until the finger lifts: sideways moves characters, up and down
 *       moves lines.
 * </ul>
 * A tap, or a drag that leaves upwards before it turns sideways, is left to the keyboard. Plain
 * logic, no Android: the keyboard feeds it touch positions in pixels and acts on what it returns.
 */
public final class SpaceCursor {
    /** Sideways travel before a swipe starts; it must also be more sideways than up or down. */
    static final float START_SLOP_DP = 12;
    static final float SWIPE_STEP_DP = 10;
    static final float TRACKPAD_STEP_X_DP = 9;
    static final float TRACKPAD_STEP_Y_DP = 24;

    enum State { IDLE, ARMED, SWIPE, TRACKPAD }

    private final float mSlop, mSwipeStep, mPadStepX, mPadStepY;
    private State mState = State.IDLE;
    private float mDownX, mDownY;
    private float mAnchorX, mAnchorY;
    private float mLastX, mLastY;

    /** @param density pixels per dp */
    public SpaceCursor(float density) {
        mSlop = START_SLOP_DP * density;
        mSwipeStep = SWIPE_STEP_DP * density;
        mPadStepX = TRACKPAD_STEP_X_DP * density;
        mPadStepY = TRACKPAD_STEP_Y_DP * density;
    }

    State state() {
        return mState;
    }

    /** A finger went down on the spacebar. */
    public void onDownOnSpace(float x, float y) {
        mState = State.ARMED;
        mDownX = mLastX = x;
        mDownY = mLastY = y;
    }

    /** A finger went down anywhere else, or tracking was cancelled. */
    public void reset() {
        mState = State.IDLE;
    }

    /** True while a swipe or the trackpad owns the finger: the keyboard ignores its moves. */
    public boolean isActive() {
        return mState == State.SWIPE || mState == State.TRACKPAD;
    }

    public boolean isArmed() {
        return mState == State.ARMED;
    }

    public boolean isTrackpad() {
        return mState == State.TRACKPAD;
    }

    /**
     * The finger moved. Returns the cursor move, {characters right, lines down}; both zero when
     * nothing moves. Check {@link #isActive()} afterwards: a swipe may have just started.
     */
    public int[] onMove(float x, float y) {
        mLastX = x;
        mLastY = y;
        switch (mState) {
            case ARMED: {
                float dx = x - mDownX, dy = y - mDownY;
                if (Math.abs(dx) >= mSlop && Math.abs(dx) > Math.abs(dy)) {
                    // Start stepping from here, so the swipe doesn't jump by the slop.
                    mState = State.SWIPE;
                    mAnchorX = x;
                } else if (Math.abs(dy) >= mSlop && Math.abs(dy) > Math.abs(dx)) {
                    // Off upwards or downwards: an ordinary slide to another key.
                    mState = State.IDLE;
                }
                return new int[] {0, 0};
            }
            case SWIPE: {
                int chars = steps(x - mAnchorX, mSwipeStep);
                mAnchorX += chars * mSwipeStep;
                return new int[] {chars, 0};
            }
            case TRACKPAD: {
                int chars = steps(x - mAnchorX, mPadStepX);
                int lines = steps(y - mAnchorY, mPadStepY);
                mAnchorX += chars * mPadStepX;
                mAnchorY += lines * mPadStepY;
                return new int[] {chars, lines};
            }
            default:
                return new int[] {0, 0};
        }
    }

    /** The long-press time passed. Returns true if the trackpad starts now. */
    public boolean onLongPress() {
        if (mState != State.ARMED) return false;
        mState = State.TRACKPAD;
        mAnchorX = mLastX;
        mAnchorY = mLastY;
        return true;
    }

    /** The finger lifted. Returns true if a swipe or the trackpad used it: no space is typed. */
    public boolean onUp() {
        boolean used = isActive();
        mState = State.IDLE;
        return used;
    }

    /**
     * Up and down moves are arrow keys. Where an arrow has nowhere to go, Android passes it on
     * to the app, which moves focus out of the text field (in a one-line Telegram message the
     * chat scrolled and the field vanished). On its first line a text field moves the cursor to
     * the start, and on its last line to the end, so an arrow only escapes once the cursor is
     * already there. The keyboard can't see where lines wrap, so lines are sent one at a time,
     * each only while there is text on that side of the cursor.
     *
     * @param direction negative: up; positive: down.
     * @return whether to send one more line in that direction.
     */
    public static boolean canMoveLine(int direction, boolean textBefore, boolean textAfter) {
        if (direction < 0) return textBefore;
        if (direction > 0) return textAfter;
        return false;
    }

    /**
     * Likewise for sideways moves: an arrow past the start or end of the text would also leave
     * the field. Keeps a move within the characters around the cursor (a character outside the
     * Basic Multilingual Plane counts as two, so this can only allow too much, never too
     * little; the editor then stops at the end, which is harmless as the window is a bound).
     */
    public static int charsThatFit(int chars, CharSequence before, CharSequence after) {
        if (chars < 0) {
            if (before == null) return 0;
            return Math.max(chars, -before.length());
        }
        if (chars > 0) {
            if (after == null) return 0;
            return Math.min(chars, after.length());
        }
        return 0;
    }

    private static int count(CharSequence s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    /** Whole steps in a distance, towards zero. */
    static int steps(float distance, float step) {
        return (int) (distance / step);
    }
}
