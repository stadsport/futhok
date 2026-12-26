package dev.flowtype.ime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

/**
 * The tail of a held key's popup: it joins the box of options, which floats clear of the finger, to
 * the key it belongs to. Only the drawing moves up; sliding picks options as if the box were at the
 * key, so the finger never has to follow it.
 */
public final class PopupTail extends View {
    /** How far the box stays above the key, as a share of the key's height, and at least. */
    static final float CLEARANCE = 0.6f;
    static final float MIN_CLEARANCE_DP = 26;
    private static final float CORNER_DP = 12;

    private final float mDp = getResources().getDisplayMetrics().density;
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mShape = new Path();
    private final Path mSides = new Path();

    public PopupTail(final Context themed) {
        super(themed);
        final int panel = KeyboardStyle.backdrop(themed);
        mFill.setColor(panel);
        mOutline.setStyle(Paint.Style.STROKE);
        mOutline.setStrokeWidth(Math.max(1, Math.round(mDp)));
        // The panel's own outline (docs/STYLE.md).
        mOutline.setColor(KeyboardStyle.panelBorder(themed));
    }

    /** How far up to move a box that ends at [bottom] so it clears a key; 0 if it does already. */
    public static float lift(final float top, final float bottom, final float keyTop,
            final float keyHeight, final float dp) {
        final float clear = Math.max(MIN_CLEARANCE_DP * dp, CLEARANCE * keyHeight);
        // Not off the top of the window.
        return Math.max(0, Math.min(top, bottom - (keyTop - clear)));
    }

    /** Joins [box] to [key], both in [parent]'s coordinates. */
    public void join(final ViewGroup parent, final RectF box, final RectF key) {
        final float corner = CORNER_DP * mDp;
        final float left = Math.max(box.left + corner, key.left);
        final float right = Math.max(left + corner, Math.min(box.right - corner, key.right));
        final float tip = key.centerX();
        final float half = Math.min(key.width() * 0.22f, 9 * mDp);
        // From just inside the box, over its outline, to just inside the key.
        final float top = box.bottom - mOutline.getStrokeWidth();
        final float bottom = key.top + 6 * mDp;
        final float pad = 2 * mDp;
        final float x = Math.min(left, tip - half) - pad;
        final float width = Math.max(right, tip + half) + pad - x;
        final float height = bottom - top;
        if (height <= 0) return;

        mSides.rewind();
        mSides.moveTo(left - x, 0);
        mSides.cubicTo(left - x + (tip - half - left) * 0.6f, 0, tip - half - x, height * 0.35f,
                tip - half - x, height - half);
        mSides.arcTo(tip - half - x, height - 2 * half, tip + half - x, height, 180, -180, false);
        mSides.cubicTo(tip + half - x, height * 0.35f, right - x - (right - tip - half) * 0.6f, 0,
                right - x, 0);
        mShape.set(mSides);
        mShape.close();

        remove();
        parent.addView(this, new ViewGroup.LayoutParams(Math.round(width), Math.round(height + pad)));
        setX(x);
        setY(top);
        invalidate();
    }

    public void remove() {
        final ViewGroup parent = (ViewGroup) getParent();
        if (parent != null) parent.removeView(this);
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        canvas.drawPath(mShape, mFill);
        canvas.drawPath(mSides, mOutline);
    }
}
