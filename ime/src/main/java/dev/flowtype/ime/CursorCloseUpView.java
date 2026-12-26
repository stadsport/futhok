package dev.flowtype.ime;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * The cursor close-up: a magnifier lens across the suggestion row while the cursor moves from
 * the spacebar. Large text with the cursor fixed in the middle as an accent caret, the word it
 * is in highlighted, the rest dimmer, fading out at both edges; the text glides as the cursor
 * moves. Shows a {@link CursorCloseUp}; holds no text once hidden.
 */
public final class CursorCloseUpView extends View {
    private static final long GLIDE_MS = 120;
    private static final float MAX_TEXT_SP = 26;

    private final float mDp, mSp;
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPanel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mWordFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final float CARET_DP = 2;
    private final Paint mCaret = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEnd = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final RectF mLens = new RectF();
    private final Paint mFadeRight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float mFadeWidth;

    private int mColorText = Color.WHITE, mColorDim = 0xFFA8A8A8, mColorAccent = 0xFFE53935;
    private CursorCloseUp mModel;
    private float mOffsetX, mOffsetY, mAlpha = 1f;
    private ValueAnimator mGlide;

    public CursorCloseUpView(Context context) {
        this(context, null);
    }

    public CursorCloseUpView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDp = getResources().getDisplayMetrics().density;
        mSp = getResources().getDisplayMetrics().scaledDensity;
        mText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mOutline.setStyle(Paint.Style.STROKE);
        mOutline.setStrokeWidth(1.5f * mDp);
        mCaret.setStrokeCap(Paint.Cap.ROUND);
        mEnd.setStrokeCap(Paint.Cap.ROUND);
        mEnd.setStrokeWidth(2 * mDp);
        mFade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        mFadeRight.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        applyColors();
    }

    /** Colours from the keyboard theme: main text, dimmer text, and the accent. */
    public void setColors(int text, int dim, int accent) {
        mColorText = text;
        mColorDim = dim;
        mColorAccent = accent;
        applyColors();
        invalidate();
    }

    private void applyColors() {
        mPanel.setColor(withAlpha(mColorText, 0.08f));
        mOutline.setColor(withAlpha(mColorAccent, 0.55f));
        mWordFill.setColor(withAlpha(mColorAccent, 0.22f));
        mCaret.setColor(mColorAccent);
        mGlow.setColor(withAlpha(mColorAccent, 0.28f));
        mEnd.setColor(withAlpha(mColorDim, 0.6f));
    }

    private static int withAlpha(int color, float alpha) {
        return (color & 0x00FFFFFF) | (Math.round(alpha * Color.alpha(color)) << 24);
    }

    /**
     * Shows the text around the cursor. {@code movedChars} and {@code movedLines} are how the
     * cursor just moved, so the text glides from where it was; 0 and 0 for no glide.
     */
    public void show(CursorCloseUp model, int movedChars, int movedLines) {
        float fromX = 0, fromY = 0, fromAlpha = 1f;
        if (mModel != null && model != null && getWidth() > 0) {
            textSize();
            if (movedLines != 0) {
                fromY = Math.signum(movedLines) * getHeight() * 0.35f;
                fromAlpha = 0.3f;
            } else if (movedChars < 0) {
                // Moved left: the crossed characters are now just after the cursor.
                int n = Math.min(-movedChars, model.after.length());
                fromX = -mText.measureText(model.after, 0, n);
            } else if (movedChars > 0) {
                int n = Math.min(movedChars, model.before.length());
                fromX = mText.measureText(model.before, model.before.length() - n, model.before.length());
            }
        }
        mModel = model;
        glide(fromX, fromY, fromAlpha);
    }

    /** Hides the lens and forgets the text. */
    public void clear() {
        if (mGlide != null) mGlide.cancel();
        mModel = null;
        invalidate();
    }

    private void glide(float fromX, float fromY, float fromAlpha) {
        if (mGlide != null) mGlide.cancel();
        if (fromX == 0 && fromY == 0 && fromAlpha == 1f) {
            mOffsetX = mOffsetY = 0;
            mAlpha = 1f;
            invalidate();
            return;
        }
        mGlide = ValueAnimator.ofFloat(1f, 0f);
        mGlide.setDuration(GLIDE_MS);
        mGlide.setInterpolator(new DecelerateInterpolator(1.6f));
        mGlide.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            mOffsetX = fromX * f;
            mOffsetY = fromY * f;
            mAlpha = 1f - (1f - fromAlpha) * f;
            invalidate();
        });
        mGlide.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mLens.set(6 * mDp, 3 * mDp, w - 6 * mDp, h - 3 * mDp);
        mFadeWidth = Math.min(40 * mDp, w / 6f);
        mFade.setShader(new LinearGradient(mLens.left, 0, mLens.left + mFadeWidth, 0,
                Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        mFadeRight.setShader(new LinearGradient(mLens.right - mFadeWidth, 0, mLens.right, 0,
                Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP));
    }

    private float textSize() {
        float size = Math.min(MAX_TEXT_SP * mSp, getHeight() * 0.56f);
        mText.setTextSize(size);
        return size;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        CursorCloseUp m = mModel;
        if (m == null || getWidth() == 0) return;
        float w = getWidth(), h = getHeight();
        float size = textSize();

        // The lens.
        float radius = mLens.height() / 2;
        canvas.drawRoundRect(mLens, radius, radius, mPanel);
        canvas.drawRoundRect(mLens, radius, radius, mOutline);

        int layer = canvas.saveLayer(mLens, null);
        canvas.clipRect(mLens);
        float cx = w / 2 + mOffsetX;
        float cy = h / 2 + mOffsetY;
        float baseline = cy - (mText.ascent() + mText.descent()) / 2;
        // Just room for the caret: any more reads as a space that isn't there.
        float gap = CARET_DP * mDp / 2 + 0.5f * mDp;
        int alpha = Math.round(255 * mAlpha);

        // The word the cursor is in, on a soft accent pill.
        if (m.hasWord()) {
            float left = cx - gap - mText.measureText(m.before, m.wordStart, m.before.length());
            float right = cx + gap + mText.measureText(m.after, 0, m.wordEnd);
            float pad = 6 * mDp;
            mRect.set(left - pad, cy - size * 0.72f, right + pad, cy + size * 0.72f);
            mWordFill.setAlpha(Math.round(Color.alpha(mWordFill.getColor()) * mAlpha));
            canvas.drawRoundRect(mRect, mRect.height() / 2, mRect.height() / 2, mWordFill);
            applyColors();
        }

        // Text before the cursor, ending at it: context dim, the word bright.
        float x = cx - gap;
        String wordBefore = m.before.substring(m.wordStart);
        String restBefore = m.before.substring(0, m.wordStart);
        x -= mText.measureText(wordBefore);
        drawText(canvas, wordBefore, x, baseline, mColorText, alpha);
        x -= mText.measureText(restBefore);
        drawText(canvas, restBefore, x, baseline, mColorDim, alpha);
        if (m.atStart) drawEnd(canvas, x - 6 * mDp, cy, size);

        // Text after the cursor.
        x = cx + gap;
        String wordAfter = m.after.substring(0, m.wordEnd);
        String restAfter = m.after.substring(m.wordEnd);
        drawText(canvas, wordAfter, x, baseline, mColorText, alpha);
        x += mText.measureText(wordAfter);
        drawText(canvas, restAfter, x, baseline, mColorDim, alpha);
        x += mText.measureText(restAfter);
        if (m.atEnd) drawEnd(canvas, x + 6 * mDp, cy, size);

        // Fade the text out towards both ends of the lens.
        canvas.drawRect(0, 0, mLens.left + mFadeWidth, h, mFade);
        canvas.drawRect(mLens.right - mFadeWidth, 0, w, h, mFadeRight);
        canvas.restoreToCount(layer);

        // The caret stays in the middle, over the fade: a glow and a bar.
        float half = size * 0.68f;
        float mid = w / 2;
        mGlow.setStrokeCap(Paint.Cap.ROUND);
        mGlow.setStrokeWidth(7 * mDp);
        canvas.drawLine(mid, h / 2 - half, mid, h / 2 + half, mGlow);
        mCaret.setStrokeWidth(CARET_DP * mDp);
        canvas.drawLine(mid, h / 2 - half, mid, h / 2 + half, mCaret);
    }

    private void drawText(Canvas canvas, String s, float x, float baseline, int color, int alpha) {
        if (s.isEmpty()) return;
        mText.setColor(color);
        mText.setAlpha(Math.round(Color.alpha(color) * alpha / 255f));
        canvas.drawText(s, x, baseline, mText);
    }

    /** A short bar where the text starts or ends. */
    private void drawEnd(Canvas canvas, float x, float cy, float size) {
        canvas.drawLine(x, cy - size * 0.45f, x, cy + size * 0.45f, mEnd);
    }
}
