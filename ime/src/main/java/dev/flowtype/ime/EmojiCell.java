package dev.flowtype.ime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;

import com.android.inputmethod.latin.R;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * One emoji to tap, with a small corner when holding it offers skin tones. It draws the text itself:
 * a TextView lays its text out anew for each emoji, which is too slow for scrolling at 120 Hz.
 */
public final class EmojiCell extends View {
    private final TextPaint mPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private String mText = "";
    private float mTextWidth;
    private int mMinWidth;
    private final Paint mCorner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private boolean mHasTones;
    private int mShadow;

    public EmojiCell(final Context context, final int textColor, final int dimColor) {
        super(context);
        mPaint.setColor(textColor);
        mPaint.setTextAlign(Paint.Align.CENTER);
        setFocusable(true);
        setBackgroundResource(R.drawable.flow_flat_key);
        setHapticFeedbackEnabled(false);
        setSoundEffectsEnabled(false);
        mCorner.setColor(dimColor);
        mCorner.setAlpha(0x99);
    }

    /** Whether it casts a shadow downwards, as the keys do; on a text smiley that would only blur it. */
    public void castShadow(final boolean on) {
        if (!on) {
            mPaint.clearShadowLayer();
            return;
        }
        if (mShadow == 0) {
            mShadow = KeyboardStyle.isLightColor(KeyboardStyle.backdrop(getContext()))
                    ? 0x40000000 : 0x80000000;
        }
        final float dp = getResources().getDisplayMetrics().density;
        mPaint.setShadowLayer(1.5f * dp, 0, 2 * dp, mShadow);
    }

    /** [emoji] is null for one that the set doesn't have, such as a text smiley. */
    public void show(final String text, final EmojiSet.Emoji emoji, final float textPx) {
        mPaint.setTextSize(textPx);
        mText = text;
        final float width = mPaint.measureText(text);
        final ViewGroup.LayoutParams place = getLayoutParams();
        // In a row of equal cells the text's width changes nothing.
        if (width != mTextWidth && (place == null || place.width == ViewGroup.LayoutParams.WRAP_CONTENT)) {
            requestLayout();
        }
        mTextWidth = width;
        setContentDescription(emoji == null ? text : emoji.name);
        final boolean tones = emoji != null && !emoji.tones.isEmpty();
        if (tones && !mHasTones) ScreenReader.nameActions(this, 0, R.string.flow_do_tones);
        if (!tones && mHasTones) ScreenReader.noLongClick(this);
        mHasTones = tones;
        invalidate();
    }

    public void setMinWidth(final int width) {
        mMinWidth = width;
        requestLayout();
    }

    @Override
    protected void onMeasure(final int widthMeasureSpec, final int heightMeasureSpec) {
        final int width = Math.max(mMinWidth, (int) Math.ceil(mTextWidth));
        final int height = (int) Math.ceil(mPaint.descent() - mPaint.ascent());
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        canvas.drawText(mText, getWidth() / 2f,
                (getHeight() - mPaint.descent() - mPaint.ascent()) / 2f, mPaint);
        if (!mHasTones) return;
        final float size = 5 * getResources().getDisplayMetrics().density;
        // At the emoji's own corner, as cells can be much bigger than their emoji.
        final float reach = mPaint.getTextSize() * 0.6f + size;
        final float right = Math.min(getWidth() - size * 0.8f, getWidth() / 2f + reach);
        final float bottom = Math.min(getHeight() - size * 0.8f, getHeight() / 2f + reach);
        mPath.rewind();
        mPath.moveTo(right, bottom - size);
        mPath.lineTo(right, bottom);
        mPath.lineTo(right - size, bottom);
        mPath.close();
        canvas.drawPath(mPath, mCorner);
    }

    /** Offers [emoji] without a skin tone and in each of the five, above [anchor]. */
    public static PopupWindow offerTones(final View anchor, final EmojiSet.Emoji emoji,
            final int textColor, final int dimColor, final Consumer<String> chosen) {
        final Context context = anchor.getContext();
        final float dp = context.getResources().getDisplayMetrics().density;
        final int cell = Math.round(46 * dp);
        final int pad = Math.round(4 * dp);
        final LinearLayout row = new LinearLayout(context);
        row.setPadding(pad, pad, pad, pad);
        final GradientDrawable panel = new GradientDrawable();
        panel.setCornerRadius(12 * dp);
        panel.setColor(KeyboardStyle.backdrop(context));
        panel.setStroke(Math.round(dp), dimColor);
        row.setBackground(panel);
        ScreenReader.namePane(row, R.string.flow_emoji_tones);
        final PopupWindow popup = new PopupWindow(row, 6 * cell + 2 * pad, cell + 2 * pad);
        final List<String> versions = new ArrayList<>();
        versions.add(emoji.text);
        versions.addAll(emoji.tones);
        final String[] names = context.getResources().getStringArray(R.array.flow_skin_tones);
        for (int i = 0; i < versions.size(); i++) {
            final String version = versions.get(i);
            final EmojiCell view = new EmojiCell(context, textColor, dimColor);
            view.show(version, null, 28 * dp);
            view.setContentDescription(emoji.name + ", " + names[i]);
            view.setOnClickListener(v -> {
                popup.dismiss();
                chosen.accept(version);
            });
            row.addView(view, new LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        popup.setOutsideTouchable(true);
        popup.setElevation(8 * dp);
        final int[] at = new int[2];
        anchor.getLocationInWindow(at);
        final int wanted = at[0] + (anchor.getWidth() - popup.getWidth()) / 2;
        final int x = Math.max(0, Math.min(wanted, anchor.getRootView().getWidth() - popup.getWidth()));
        popup.showAtLocation(anchor, Gravity.TOP | Gravity.LEFT, x, at[1] - popup.getHeight());
        return popup;
    }
}
