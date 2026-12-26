package dev.flowtype.ime;

/** The geometry of the tilted split keyboard ({@link SplitTilt}), without anything of Android's. */
public class TiltMath {
    /** The steepest the slider goes, in degrees. */
    public static final int MAX_DEGREES = 15;
    /** How much of the keyboard's width each half takes, unless its keys were widened. */
    static final float HALF_WIDTH = 0.4f;
    /** The halves come no closer to the middle than this (fraction of the keyboard's width). */
    private static final float MIDDLE_MARGIN = 0.005f;
    private static final float EDGE_MARGIN = 0.02f;

    /** The angle in use: what was asked for, or less where the halves would meet. */
    public final float degrees;
    private final float mWidth, mHeight, mHalf, mReach;
    private final float mSin, mCos;

    /**
     * [width] and [height] are the straight keyboard's; [half] is how far the wider half reaches from
     * its outer edge.
     */
    public TiltMath(final float degrees, final float width, final float height, final float half) {
        this(degrees, width, height, half, half);
    }

    /**
     * [reach] is how far the widest half of any page of this keyboard reaches. The angle and the
     * height go by it, so they are the same on every page and no key moves between the letters and
     * the numbers, whose spacebars are shorter.
     */
    public TiltMath(final float degrees, final float width, final float height, final float half,
            final float reach) {
        mReach = Math.max(half, reach);
        this.degrees = fit(degrees, width, height, mReach);
        mWidth = width;
        mHeight = height;
        mHalf = half;
        mSin = (float) Math.sin(Math.toRadians(this.degrees));
        mCos = (float) Math.cos(Math.toRadians(this.degrees));
    }

    /** The most of [degrees] at which a turned half still stays on its side of the middle. */
    private static float fit(final float degrees, final float width, final float height, final float half) {
        final double room = width * (0.5 - MIDDLE_MARGIN);
        float angle = Math.max(0, Math.min(MAX_DEGREES, degrees));
        while (angle > 0) {
            final double a = Math.toRadians(angle);
            if (half * Math.cos(a) + height * Math.sin(a) <= room) return angle;
            angle -= 0.25f;
        }
        return 0;
    }

    /** The height the turned halves need. */
    public int height() {
        return (int) Math.ceil(mReach * mSin + mHeight * mCos);
    }

    /** The height a keyboard of [width] by [height] takes when turned by [degrees]. */
    public static int tiltedHeight(final float degrees, final float width, final float height, final float half) {
        return degrees <= 0 ? Math.round(height) : new TiltMath(degrees, width, height, half).height();
    }

    /** The straight height that takes [total] when turned: the other way round of tiltedHeight. */
    public static float straightHeight(final float degrees, final float width, final float total, final float half) {
        if (degrees <= 0) return total;
        float low = 0, high = 2 * total;
        for (int i = 0; i < 30; i++) {
            final float mid = (low + high) / 2;
            final TiltMath t = new TiltMath(degrees, width, mid, half);
            if (t.mReach * t.mSin + t.mHeight * t.mCos < total) low = mid;
            else high = mid;
        }
        return (low + high) / 2;
    }

    public boolean isLeft(final float x) {
        return x < mWidth / 2;
    }

    /** How far a canvas turns for a half, in degrees, after moving by {@link #canvasX} and canvasY. */
    public float canvasDegrees(final boolean left) {
        return left ? degrees : -degrees;
    }

    public float canvasX(final boolean left) {
        return left ? mHeight * mSin : mWidth - mWidth * mCos - mHeight * mSin;
    }

    public float canvasY(final boolean left) {
        return left ? 0 : mWidth * mSin;
    }

    /** Where a point of the straight keyboard is on the screen. */
    public float[] toScreen(final boolean left, final float x, final float y) {
        final float sin = left ? mSin : -mSin;
        return new float[] {x * mCos - y * sin + canvasX(left), x * sin + y * mCos + canvasY(left)};
    }

    /** Where a touch on the screen is on the straight keyboard, read as a touch on that half. */
    public float[] toKeys(final boolean left, final float x, final float y) {
        final float sin = left ? mSin : -mSin;
        final float dx = x - canvasX(left), dy = y - canvasY(left);
        return new float[] {dx * mCos + dy * sin, -dx * sin + dy * mCos};
    }

    /**
     * A touch anywhere on the screen, read by the half it is on. In the gap the straight layout's
     * width is stretched or squeezed so that both halves agree at the middle: a swipe from one half
     * to the other moves on without a jump.
     */
    public float[] toKeysAcross(final float x, final float y) {
        final boolean left = isLeft(x);
        final float[] at = toKeys(left, x, y);
        final float middle = middleAt(at[1]), edge = edge(middle);
        final float out = left ? at[0] : mWidth - at[0];
        if (out <= edge) return at;
        final float moved = edge + (out - edge) * (mWidth / 2 - edge) / (middle - edge);
        at[0] = left ? moved : mWidth - moved;
        return at;
    }

    /** Where {@link #toKeysAcross} took a point from. */
    public float[] toScreenAcross(final float x, final float y) {
        final boolean left = isLeft(x);
        final float middle = middleAt(y), edge = edge(middle);
        float out = left ? x : mWidth - x;
        if (out > edge) out = edge + (out - edge) * (middle - edge) / (mWidth / 2 - edge);
        return toScreen(left, left ? out : mWidth - out, y);
    }

    /** How far along a turned row, from its outer edge, the middle of the screen is. */
    private float middleAt(final float y) {
        return Math.max((mWidth / 2 - mHeight * mSin + y * mSin) / mCos, mHalf + 2);
    }

    /** Where the gap starts to be stretched: a little past the last key, whose taps stay exact. */
    private float edge(final float middle) {
        return mHalf + Math.min(EDGE_MARGIN * mWidth,
                (Math.min(middle, mWidth / 2) - mHalf) / 2);
    }
}
