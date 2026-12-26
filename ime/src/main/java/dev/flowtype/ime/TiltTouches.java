package dev.flowtype.ime;

import android.view.MotionEvent;

/**
 * Turns touches on a tilted split keyboard ({@link SplitTilt}) back into the straight layout, so a
 * swipe can run from one half to the other. While a finger chooses from a long-press popup, which
 * is drawn upright, its movements are left upright too.
 */
public final class TiltTouches {
    /** Pointer ids are small numbers; a phone has at most this many fingers on it. */
    private static final int MOST = 32;
    private final int[][] mUpright = new int[MOST][];

    void down(final int id) {
        mUpright[id % MOST] = null;
    }

    /** From now on [id] is on a popup that was moved by [shift] from where the straight layout has it. */
    public void upright(final int id, final int[] shift) {
        mUpright[id % MOST] = shift;
    }

    float[] map(final SplitTilt tilt, final int id, final float x, final float y) {
        return map(tilt, mUpright[id % MOST], x, y);
    }

    static float[] map(final TiltMath tilt, final int[] upright, final float x, final float y) {
        return upright != null ? new float[] {x - upright[0], y - upright[1]} : tilt.toKeysAcross(x, y);
    }

    /**
     * The event as the straight keyboard would have got it, with the points in between that Android
     * packs into it, which swipes are read from. The caller recycles it.
     */
    public MotionEvent toKeys(final SplitTilt tilt, final MotionEvent e) {
        final int action = e.getActionMasked(), count = e.getPointerCount(), past = e.getHistorySize();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            down(e.getPointerId(e.getActionIndex()));
        }
        final MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[count];
        for (int i = 0; i < count; i++) {
            props[i] = new MotionEvent.PointerProperties();
            e.getPointerProperties(i, props[i]);
        }
        final MotionEvent out = MotionEvent.obtain(e.getDownTime(),
                past > 0 ? e.getHistoricalEventTime(0) : e.getEventTime(), e.getAction(), count, props,
                coords(tilt, e, props, past > 0 ? 0 : -1), e.getMetaState(), e.getButtonState(),
                e.getXPrecision(), e.getYPrecision(), e.getDeviceId(), e.getEdgeFlags(), e.getSource(),
                e.getFlags());
        for (int h = 1; h < past; h++) {
            out.addBatch(e.getHistoricalEventTime(h), coords(tilt, e, props, h), e.getMetaState());
        }
        if (past > 0) out.addBatch(e.getEventTime(), coords(tilt, e, props, -1), e.getMetaState());
        return out;
    }

    /** Every finger's place at one moment: [at] in the event's history, or -1 for now. */
    private MotionEvent.PointerCoords[] coords(final SplitTilt tilt, final MotionEvent e,
            final MotionEvent.PointerProperties[] props, final int at) {
        final MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[props.length];
        for (int i = 0; i < props.length; i++) {
            coords[i] = new MotionEvent.PointerCoords();
            if (at < 0) e.getPointerCoords(i, coords[i]);
            else e.getHistoricalPointerCoords(i, at, coords[i]);
            final float[] on = map(tilt, props[i].id, coords[i].x, coords[i].y);
            coords[i].x = on[0];
            coords[i].y = on[1];
        }
        return coords;
    }
}
