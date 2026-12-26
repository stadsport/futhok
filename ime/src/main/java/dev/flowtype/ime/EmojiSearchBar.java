package dev.flowtype.ime;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import com.android.inputmethod.latin.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Emoji search, above the keys in place of the suggestions: a row of matching emoji and the search
 * box under it. The keyboard types into the box (LatinIME sends it the keys), never into the app;
 * what was typed is forgotten when the search closes.
 */
public final class EmojiSearchBar extends LinearLayout {
    public interface Listener {
        void onEmojiChosen(String emoji);
        /** The back arrow: to all emoji. */
        void onSearchLeft();
    }

    private static final int MAX_RESULTS = 60;
    private static final int MAX_QUERY = 40;
    private static final long SAY_MS = 900;
    private static final long GROW_MS = 220;

    private final int mTextColor;
    private final int mDimColor;
    private final HorizontalScrollView mScroller;
    private final LinearLayout mResults;
    private final LinearLayout mPill;
    private ValueAnimator mGrowing;
    private final TextView mBox;
    private final ImageButton mClear;
    private final StringBuilder mQuery = new StringBuilder();
    private final List<String> mShown = new ArrayList<>();
    private final EmojiChoices mChoices;
    private boolean mMayRemember;
    private EmojiIndex mIndex;
    private PopupWindow mTones;
    private Listener mListener;

    public EmojiSearchBar(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        mChoices = new EmojiChoices(FlowPrefs.get(context));
        final TypedArray strip = context.obtainStyledAttributes(null, R.styleable.SuggestionStripView,
                R.attr.suggestionStripViewStyle, R.style.SuggestionStripView);
        mTextColor = strip.getColor(R.styleable.SuggestionStripView_colorAutoCorrect, Color.WHITE);
        mDimColor = strip.getColor(R.styleable.SuggestionStripView_colorSuggested, Color.GRAY);
        strip.recycle();

        final int row = getResources().getDimensionPixelSize(R.dimen.config_suggestions_strip_height);
        mResults = new LinearLayout(context);
        mScroller = new HorizontalScrollView(context);
        mScroller.setHorizontalScrollBarEnabled(false);
        mScroller.setFillViewport(true);
        mScroller.addView(mResults, new HorizontalScrollView.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        addView(mScroller, new LayoutParams(LayoutParams.MATCH_PARENT, row));

        // One box as wide as the row, with the way back and the clear button inside.
        mPill = new LinearLayout(context);
        mPill.setGravity(Gravity.CENTER_VERTICAL);
        mPill.setBackground(searchOutline(context));
        mPill.setClipToOutline(true);
        final ImageButton back = button(R.drawable.flow_ic_back, R.string.flow_emoji_search_back);
        back.setOnClickListener(v -> mListener.onSearchLeft());
        mPill.addView(back, new LayoutParams(row, LayoutParams.MATCH_PARENT));
        mBox = new TextView(context);
        asSearchBox(mBox);
        mBox.setBackground(null);
        mBox.setCompoundDrawablesRelative(null, null, null, null);
        mBox.setPadding(dp(4), 0, 0, 0);
        mPill.addView(mBox, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        mClear = button(R.drawable.flow_ic_clear, R.string.flow_emoji_search_clear);
        mClear.setOnClickListener(v -> {
            mQuery.setLength(0);
            refresh();
        });
        mPill.addView(mClear, new LayoutParams(row, LayoutParams.MATCH_PARENT));
        // Where the emoji panel's small box is, so that it can grow out of that.
        final LayoutParams pill = new LayoutParams(LayoutParams.MATCH_PARENT, row - 2 * dp(4));
        pill.setMargins(dp(8), dp(4), dp(8), dp(4));
        addView(mPill, pill);
        ScreenReader.namePane(this, R.string.flow_emoji_search);
        setVisibility(GONE);
    }

    public void setListener(final Listener listener) {
        mListener = listener;
    }

    /**
     * Opens an empty search; the emoji used last show until something is typed. The box grows from
     * [fromWidth], the panel's, to fill the row; 0 for at once.
     */
    public void open(final boolean mayRemember, final int fromWidth) {
        grow(fromWidth);
        mQuery.setLength(0);
        mMayRemember = mayRemember;
        setVisibility(VISIBLE);
        refresh();
        EmojiIndex.get(getContext(), index -> {
            mIndex = index;
            if (isOpen()) refresh();
        });
    }

    private void grow(final int from) {
        if (mGrowing != null) mGrowing.cancel();
        final View parent = (View) getParent();
        final int to = (parent == null ? 0 : parent.getWidth()) - 2 * dp(8);
        if (from <= 0 || to <= from || !ValueAnimator.areAnimatorsEnabled()) {
            setPillWidth(LayoutParams.MATCH_PARENT);
            return;
        }
        setPillWidth(from);
        mGrowing = ValueAnimator.ofInt(from, to);
        mGrowing.setDuration(GROW_MS);
        mGrowing.setInterpolator(new DecelerateInterpolator(1.6f));
        mGrowing.addUpdateListener(a -> setPillWidth((int) a.getAnimatedValue()));
        mGrowing.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(final Animator animation) {
                setPillWidth(LayoutParams.MATCH_PARENT); // also after a fold or a resize
            }
        });
        mGrowing.start();
    }

    private void setPillWidth(final int width) {
        mPill.getLayoutParams().width = width;
        mPill.requestLayout();
    }

    public void close() {
        if (mGrowing != null) mGrowing.cancel();
        dismissTones();
        removeCallbacks(mSayFound);
        setVisibility(GONE);
        mQuery.setLength(0);
        mBox.setText("");
        mResults.removeAllViews();
        mShown.clear();
    }

    private void dismissTones() {
        if (mTones != null) mTones.dismiss();
        mTones = null;
    }

    private void choose(final String emoji) {
        if (mMayRemember) mChoices.used(emoji);
        mListener.onEmojiChosen(emoji);
    }

    public boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    public void type(final String text) {
        if (mQuery.length() + text.length() > MAX_QUERY) return;
        if (mQuery.length() == 0 && text.trim().isEmpty()) return;
        mQuery.append(text);
        refresh();
    }

    public void deleteLast() {
        if (mQuery.length() == 0) return;
        mQuery.setLength(mQuery.offsetByCodePoints(mQuery.length(), -1));
        refresh();
    }

    /** Enter: the best match, if something was typed. */
    public void chooseFirst() {
        if (mQuery.length() > 0 && !mShown.isEmpty()) choose(mShown.get(0));
    }

    /** Tells a screen reader what was found, once typing pauses. */
    private final Runnable mSayFound = () -> {
        if (mIndex == null || mQuery.toString().trim().isEmpty()) return;
        ScreenReader.say(this, mShown.isEmpty()
                ? getContext().getString(R.string.flow_emoji_search_none)
                : getContext().getString(R.string.flow_emoji_search_found, mShown.size(),
                        nameOf(mShown.get(0))));
    };

    private String nameOf(final String text) {
        final EmojiSet.Emoji emoji = mIndex.set.of(text);
        return emoji == null ? text : emoji.name;
    }

    private void refresh() {
        removeCallbacks(mSayFound);
        if (ScreenReader.isOn()) postDelayed(mSayFound, SAY_MS);
        dismissTones();
        final boolean empty = mQuery.toString().trim().isEmpty();
        mBox.setText(empty ? getContext().getString(R.string.flow_emoji_search) : mQuery + "|");
        mBox.setContentDescription(empty ? null
                : getContext().getString(R.string.flow_emoji_search_typed, mQuery));
        mBox.setTextColor(empty ? mDimColor : mTextColor);
        mClear.setVisibility(mQuery.length() == 0 ? INVISIBLE : VISIBLE);

        mShown.clear();
        if (mIndex != null) {
            if (empty) mShown.addAll(mChoices.recent());
            for (final EmojiSet.Emoji e : empty ? mIndex.search.popular(MAX_RESULTS)
                    : mIndex.search.find(mQuery.toString(), MAX_RESULTS)) {
                final String text = mChoices.inChosenTone(e);
                if (mShown.size() < MAX_RESULTS && !mShown.contains(text)) mShown.add(text);
            }
        }
        mResults.removeAllViews();
        for (final String emoji : mShown) mResults.addView(result(emoji));
        if (mShown.isEmpty() && !empty && mIndex != null) {
            final TextView none = new TextView(getContext());
            none.setText(R.string.flow_emoji_search_none);
            none.setTextColor(mDimColor);
            none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            none.setGravity(Gravity.CENTER_VERTICAL);
            none.setPadding(dp(16), 0, dp(16), 0);
            mResults.addView(none, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        }
        mScroller.scrollTo(0, 0);
    }

    private View result(final String text) {
        final EmojiSet.Emoji emoji = mIndex.set.of(text);
        final EmojiCell cell = new EmojiCell(getContext(), mTextColor, mDimColor);
        cell.show(text, emoji, dp(24));
        cell.setMinWidth(dp(44));
        cell.setOnClickListener(v -> choose(text));
        if (emoji != null && !emoji.tones.isEmpty()) {
            cell.setOnLongClickListener(v -> {
                mTones = EmojiCell.offerTones(v, emoji, mTextColor, mDimColor, chosen -> {
                    if (mMayRemember) mChoices.chooseTone(emoji, chosen);
                    choose(chosen);
                    refresh();
                });
                return true;
            });
        }
        cell.setLayoutParams(new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        return cell;
    }

    private ImageButton button(final int icon, final int description) {
        final ImageButton view = new ImageButton(getContext());
        view.setImageResource(icon);
        view.setColorFilter(mDimColor);
        view.setBackgroundResource(R.drawable.flow_flat_key);
        view.setContentDescription(getContext().getString(description));
        return view;
    }

    /** The look of a search box: outlined, with a magnifier. The emoji panel has one too. */
    public static void asSearchBox(final TextView view) {
        final Context context = view.getContext();
        final TypedArray strip = context.obtainStyledAttributes(null, R.styleable.SuggestionStripView,
                R.attr.suggestionStripViewStyle, R.style.SuggestionStripView);
        final int dim = strip.getColor(R.styleable.SuggestionStripView_colorSuggested, Color.GRAY);
        strip.recycle();
        final float dp = context.getResources().getDisplayMetrics().density;
        view.setBackground(searchOutline(context));
        view.setText(R.string.flow_emoji_search);
        view.setTextColor(dim);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.START);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(Math.round(10 * dp), 0, Math.round(12 * dp), 0);
        final Drawable icon = context.getDrawable(R.drawable.flow_ic_search).mutate();
        icon.setTint(dim);
        icon.setBounds(0, 0, Math.round(18 * dp), Math.round(18 * dp));
        view.setCompoundDrawablesRelative(icon, null, null, null);
        view.setCompoundDrawablePadding(Math.round(8 * dp));
    }

    /** Round ends, whatever the height. */
    private static GradientDrawable searchOutline(final Context context) {
        final TypedArray strip = context.obtainStyledAttributes(null, R.styleable.SuggestionStripView,
                R.attr.suggestionStripViewStyle, R.style.SuggestionStripView);
        final int dim = strip.getColor(R.styleable.SuggestionStripView_colorSuggested, Color.GRAY);
        strip.recycle();
        final float dp = context.getResources().getDisplayMetrics().density;
        final GradientDrawable outline = new GradientDrawable();
        outline.setCornerRadius(100 * dp);
        outline.setStroke(Math.round(dp), (dim & 0x00FFFFFF) | 0x80000000);
        return outline;
    }

    private int dp(final int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
