package dev.flowtype.ime;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import com.android.inputmethod.keyboard.emoji.EmojiPalettesView;
import com.android.inputmethod.latin.R;

import java.util.List;

/**
 * The texts copied last, in the keyboard's place and as big as it: a tap pastes one, a swipe to
 * either side deletes it. The texts are here only while the panel is open.
 */
public final class ClipboardPanel extends LinearLayout {
    public interface Listener {
        void onPaste(String text);
        void onDelete(String text);
        void onDeleteAll();
        void onLeave();
    }

    /** As much of a text as two lines could ever show. */
    private static final int MAX_SHOWN = 400;

    private final int mTextColor;
    private final int mDimColor;
    private final LinearLayout mList;
    private final ScrollView mScroller;
    private final TextView mClear;
    private final TextView mHint;
    private Listener mListener;
    private int[] mSize;

    public ClipboardPanel(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        final TypedArray strip = context.obtainStyledAttributes(null, R.styleable.SuggestionStripView,
                R.attr.suggestionStripViewStyle, R.style.SuggestionStripView);
        mTextColor = strip.getColor(R.styleable.SuggestionStripView_colorAutoCorrect, Color.WHITE);
        mDimColor = strip.getColor(R.styleable.SuggestionStripView_colorSuggested, Color.GRAY);
        strip.recycle();
        mSize = EmojiPalettesView.panelSize(context);

        final int row = getResources().getDimensionPixelSize(R.dimen.config_suggestions_strip_height);
        final LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        final ImageButton back = new ImageButton(context);
        back.setImageResource(R.drawable.flow_ic_back);
        back.setColorFilter(mDimColor);
        back.setBackgroundResource(R.drawable.flow_flat_key);
        back.setContentDescription(context.getString(R.string.flow_clipboard_back));
        back.setOnClickListener(v -> mListener.onLeave());
        top.addView(back, new LayoutParams(dp(52), LayoutParams.MATCH_PARENT));
        final TextView title = label(15, mTextColor);
        title.setText(R.string.flow_clipboard_title);
        ViewCompat.setAccessibilityHeading(title, true);
        top.addView(title, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        mClear = label(15, KeyboardStyle.accentColor(context));
        mClear.setText(R.string.flow_clipboard_clear);
        mClear.setPadding(dp(16), 0, dp(16), 0);
        mClear.setBackgroundResource(R.drawable.flow_flat_key);
        mClear.setOnClickListener(v -> mListener.onDeleteAll());
        top.addView(mClear, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        addView(top, new LayoutParams(LayoutParams.MATCH_PARENT, row));

        mList = new LinearLayout(context);
        mList.setOrientation(VERTICAL);
        mList.setPadding(dp(8), dp(4), dp(8), dp(4));
        mScroller = new ScrollView(context);
        mScroller.setFillViewport(true);
        mScroller.setVerticalScrollBarEnabled(false);
        mScroller.addView(mList);
        addView(mScroller, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        mHint = label(13, mDimColor);
        mHint.setGravity(Gravity.CENTER);
        mHint.setPadding(dp(16), dp(12), dp(16), dp(12));
        ScreenReader.namePane(this, R.string.flow_clipboard_title);
        setVisibility(GONE);
    }

    public void setListener(final Listener listener) {
        mListener = listener;
    }

    public void open(final List<String> texts) {
        mSize = EmojiPalettesView.panelSize(getContext()); // the user may have resized the keyboard
        mScroller.scrollTo(0, 0);
        show(texts);
        setVisibility(VISIBLE);
    }

    public void close() {
        setVisibility(GONE);
        mList.removeAllViews();
    }

    public boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    public void show(final List<String> texts) {
        mList.removeAllViews();
        for (final String text : texts) {
            final LayoutParams place = new LayoutParams(LayoutParams.MATCH_PARENT,
                    LayoutParams.WRAP_CONTENT);
            place.setMargins(0, dp(3), 0, dp(3));
            mList.addView(card(text), place);
        }
        mClear.setVisibility(texts.isEmpty() ? INVISIBLE : VISIBLE);
        mHint.setText(texts.isEmpty() ? R.string.flow_clipboard_empty : R.string.flow_clipboard_hint);
        // Swiping a text away is an action with a screen reader.
        mHint.setContentDescription(texts.isEmpty() ? null
                : getContext().getString(R.string.flow_clipboard_hint_spoken));
        mList.addView(mHint, texts.isEmpty()
                ? new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1)
                : new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private TextView card(final String text) {
        final TextView card = label(15, mTextColor);
        card.setText(text.length() > MAX_SHOWN ? text.substring(0, MAX_SHOWN) : text);
        card.setMaxLines(2);
        card.setEllipsize(TextUtils.TruncateAt.END);
        card.setMinHeight(dp(44));
        card.setPadding(dp(12), dp(8), dp(12), dp(8));
        final GradientDrawable outline = new GradientDrawable();
        outline.setCornerRadius(dp(8));
        outline.setStroke(dp(1), (mDimColor & 0x00FFFFFF) | 0x80000000);
        final GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(dp(8));
        mask.setColor(Color.WHITE);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33808080), outline, mask));
        card.setOnClickListener(v -> mListener.onPaste(text));
        card.setOnTouchListener(new SwipeAway(() -> mListener.onDelete(text)));
        ScreenReader.nameActions(card, R.string.flow_do_paste, 0);
        ViewCompat.addAccessibilityAction(card, getContext().getString(R.string.flow_clipboard_delete),
                (v, arguments) -> {
                    mListener.onDelete(text);
                    return true;
                });
        return card;
    }

    private TextView label(final int sp, final int color) {
        final TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setTypeface(KeyboardStyle.typeface(getContext()));
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private int dp(final int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(final int widthMeasureSpec, final int heightMeasureSpec) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(mSize[0], MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(mSize[1], MeasureSpec.EXACTLY));
    }

    /** Whether a card let go here is deleted: past a third of its width, or thrown on its way out. */
    static boolean goesAway(final float moved, final float speed, final int width,
            final float throwSpeed) {
        return Math.abs(moved) > width / 3f
                || Math.abs(speed) > throwSpeed && Math.signum(speed) == Math.signum(moved);
    }

    /** Moves a card sideways with the finger. Taps and scrolling go on as usual. */
    private static final class SwipeAway implements OnTouchListener {
        private final Runnable mDelete;
        private VelocityTracker mSpeed;
        private float mDownX;
        private boolean mSwiping;

        SwipeAway(final Runnable delete) {
            mDelete = delete;
        }

        @Override
        @android.annotation.SuppressLint("ClickableViewAccessibility") // taps stay the view's own
        public boolean onTouch(final View view, final MotionEvent event) {
            final ViewConfiguration limits = ViewConfiguration.get(view.getContext());
            final float moved = event.getRawX() - mDownX;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = event.getRawX();
                    mSwiping = false;
                    mSpeed = VelocityTracker.obtain();
                    track(event);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (mSpeed == null) return false;
                    track(event);
                    if (!mSwiping && Math.abs(moved) > limits.getScaledTouchSlop()) {
                        mSwiping = true;
                        view.getParent().requestDisallowInterceptTouchEvent(true);
                        // The card's own press ends here, so it doesn't paste.
                        final MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        view.onTouchEvent(cancel);
                        cancel.recycle();
                    }
                    if (mSwiping) {
                        view.setTranslationX(moved);
                        view.setAlpha(1 - Math.min(1, Math.abs(moved) / view.getWidth()));
                    }
                    return mSwiping;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (mSpeed == null) return false;
                    track(event);
                    mSpeed.computeCurrentVelocity(1000);
                    final float speed = mSpeed.getXVelocity();
                    mSpeed.recycle();
                    mSpeed = null;
                    if (!mSwiping) return false;
                    if (event.getActionMasked() == MotionEvent.ACTION_UP && goesAway(moved, speed,
                            view.getWidth(), 8 * limits.getScaledMinimumFlingVelocity())) {
                        view.animate().translationX(Math.signum(moved) * view.getWidth()).alpha(0)
                                .setDuration(120).withEndAction(mDelete);
                    } else {
                        view.animate().translationX(0).alpha(1).setDuration(120);
                    }
                    return true;
                default:
                    return mSwiping;
            }
        }

        /** By where the finger is on the screen, as the card moves along with it. */
        private void track(final MotionEvent event) {
            final MotionEvent onScreen = MotionEvent.obtain(event);
            onScreen.setLocation(event.getRawX(), event.getRawY());
            mSpeed.addMovement(onScreen);
            onScreen.recycle();
        }
    }
}
