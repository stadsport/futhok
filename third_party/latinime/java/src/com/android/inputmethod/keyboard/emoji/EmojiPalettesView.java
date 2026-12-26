/*
 * Copyright (C) 2013 The Android Open Source Project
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

package com.android.inputmethod.keyboard.emoji;

import static com.android.inputmethod.latin.common.Constants.NOT_A_COORDINATE;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RoundRectShape;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import com.android.inputmethod.keyboard.KeyboardActionListener;
import com.android.inputmethod.keyboard.internal.KeyDrawParams;
import com.android.inputmethod.keyboard.internal.KeyVisualAttributes;
import com.android.inputmethod.keyboard.internal.KeyboardIconsSet;
import com.android.inputmethod.latin.AudioAndHapticFeedbackManager;
import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.common.Constants;
import com.android.inputmethod.latin.utils.ResourceUtils;

import dev.flowtype.ime.EmojiCell;
import dev.flowtype.ime.EmojiChoices;
import dev.flowtype.ime.EmojiIndex;
import dev.flowtype.ime.EmojiRows;
import dev.flowtype.ime.EmojiSearchBar;
import dev.flowtype.ime.EmojiSet;
import dev.flowtype.ime.FlowPrefs;
import dev.flowtype.ime.KeyboardPlacement;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * FlowType: the emoji panel, rewritten (docs/EMOJI.md). On top a small search box, which opens
 * {@link EmojiSearchBar}, and the emoji used most; under it one long list of all emoji
 * ({@link EmojiRows}) with its sections as tabs on the left, and the way back to the letters and
 * backspace floating over it. It is exactly as big as the keyboard it takes the place of, in the size
 * the user gave it, so the app above does not move.
 */
public final class EmojiPalettesView extends LinearLayout
        implements View.OnClickListener, View.OnTouchListener {
    /** The section last shown. Sections: the emoji used last, {@link EmojiSet#GROUPS}, text smileys. */
    private static final String PREF_SECTION = "flow_emoji_page";
    private static final int RECENT = 0;
    private static final int SMILEYS = 1;
    private static final int TEXT = EmojiSet.GROUPS.size() + 1;
    private static final int SECTIONS = TEXT + 1;

    private static final int[] ICONS = {
            R.styleable.EmojiPalettesView_iconEmojiRecentsTab,
            R.styleable.EmojiPalettesView_iconEmojiCategory8Tab,
            0, // people: FlowType's own
            R.styleable.EmojiPalettesView_iconEmojiCategory9Tab,
            R.styleable.EmojiPalettesView_iconEmojiCategory10Tab,
            R.styleable.EmojiPalettesView_iconEmojiCategory11Tab,
            R.styleable.EmojiPalettesView_iconEmojiCategory12Tab,
            R.styleable.EmojiPalettesView_iconEmojiCategory13Tab,
            R.styleable.EmojiPalettesView_iconEmojiCategory14Tab,
            R.styleable.EmojiPalettesView_iconEmojiCategory15Tab,
            R.styleable.EmojiPalettesView_iconEmojiCategory6Tab,
    };
    private static final int[] DESCRIPTIONS = {
            R.string.spoken_descrption_emoji_category_recents,
            R.string.flow_emoji_smileys,
            R.string.spoken_descrption_emoji_category_people,
            R.string.spoken_descrption_emoji_category_eight_animals_nature,
            R.string.spoken_descrption_emoji_category_eight_food_drink,
            R.string.spoken_descrption_emoji_category_eight_travel_places,
            R.string.spoken_descrption_emoji_category_eight_activity,
            R.string.spoken_descrption_emoji_category_objects,
            R.string.spoken_descrption_emoji_category_symbols,
            R.string.spoken_descrption_emoji_category_flags,
            R.string.spoken_descrption_emoji_category_emoticons,
    };

    private final SharedPreferences mPrefs;
    private final String[] mText = getResources().getStringArray(R.array.emoji_emoticons);
    private final EmojiChoices mChoices;
    private final int mTextColor;
    private final int mDimColor;
    private final DeleteKeyOnTouchListener mDeleteKeyOnTouchListener =
            new DeleteKeyOnTouchListener();
    private final ImageView[] mTabs = new ImageView[SECTIONS];

    private int mPanelWidth;
    private int mPanelHeight;
    private ImageButton mDeleteKey;
    private TextView mAlphabetKey;
    private TextView mSearchBox;
    private LinearLayout mFrequent;
    private ScrollView mTabScroller;
    private ListView mList;
    private final Cells mCells = new Cells();
    private PopupWindow mTones;
    private EmojiSet mSet;
    /** The emoji used last, as shown: they don't move around while the user is looking at them. */
    private List<String> mRecent = new ArrayList<>();
    private EmojiRows mRows;
    /** The section at the top of the list, whose tab is selected. */
    private int mSection;
    /** Opened, but the tabs don't have their places yet. */
    private boolean mOpening;
    /** Where the list was told to go and hasn't been laid out yet, or -1. */
    private int mGoingTo = -1;
    private int mColumns;
    private int mTextColumns;
    private int mCellHeight;

    private KeyboardActionListener mKeyboardActionListener = KeyboardActionListener.EMPTY_LISTENER;
    private Runnable mSearchOpener = () -> {};
    private BooleanSupplier mMayRemember = () -> false;

    public EmojiPalettesView(final Context context, final AttributeSet attrs) {
        this(context, attrs, R.attr.emojiPalettesViewStyle);
    }

    public EmojiPalettesView(final Context context, final AttributeSet attrs, final int defStyle) {
        super(context, attrs, defStyle);
        // Before the first unlock, nothing is kept (dev.flowtype.ime.FlowPrefs).
        mPrefs = FlowPrefs.get(context);
        mChoices = new EmojiChoices(mPrefs);
        final TypedArray strip = context.obtainStyledAttributes(null, R.styleable.SuggestionStripView,
                R.attr.suggestionStripViewStyle, R.style.SuggestionStripView);
        mTextColor = strip.getColor(R.styleable.SuggestionStripView_colorAutoCorrect, Color.WHITE);
        mDimColor = strip.getColor(R.styleable.SuggestionStripView_colorSuggested, Color.GRAY);
        strip.recycle();
        measurePanel();
        // Have them ready when the panel opens.
        EmojiIndex.get(context, index -> mSet = index.set);
    }

    private void measurePanel() {
        final int[] size = panelSize(getContext());
        mPanelWidth = size[0];
        mPanelHeight = size[1];
    }

    /** The width and height of a panel that takes the place of the keys and the suggestions. */
    public static int[] panelSize(final Context context) {
        final KeyboardPlacement placement = KeyboardPlacement.load(context);
        final int width = placement.widthPx(ResourceUtils.getDefaultKeyboardWidth(context));
        // As tall as the keys, also when the split keyboard's halves are tilted.
        return new int[] {width, dev.flowtype.ime.SplitTilt.panelHeight(context, width,
                placement.heightPx(dev.flowtype.ime.NumberRow.defaultKeyboardHeight(context)),
                com.android.inputmethod.keyboard.KeyboardSwitcher.getInstance().flowLettersKeyboard())
                + context.getResources().getDimensionPixelSize(
                        R.dimen.config_suggestions_strip_height)};
    }

    @Override
    protected void onMeasure(final int widthMeasureSpec, final int heightMeasureSpec) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(mPanelWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(mPanelHeight, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(final boolean changed, final int left, final int top, final int right,
            final int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (!mOpening) return;
        mOpening = false;
        showTab(false);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        dev.flowtype.ime.ScreenReader.namePane(this, R.string.flow_emoji_pane);
        mSearchBox = findViewById(R.id.emoji_search_box);
        EmojiSearchBar.asSearchBox(mSearchBox);
        mSearchBox.setText(R.string.flow_emoji_search_short);
        mSearchBox.setContentDescription(getContext().getString(R.string.flow_emoji_search));
        mSearchBox.setOnClickListener(v -> {
            feedback();
            mSearchOpener.run();
        });
        mFrequent = findViewById(R.id.emoji_frequent);

        final View frame = findViewById(R.id.emoji_list_frame);
        final GradientDrawable board = new GradientDrawable();
        board.setColor(dev.flowtype.ime.KeyboardStyle.raisedBackdrop(getContext()));
        final float corner = 12 * getResources().getDisplayMetrics().density;
        board.setCornerRadii(new float[] {corner, corner, 0, 0, 0, 0, corner, corner});
        frame.setBackground(board);
        frame.setClipToOutline(true);
        mList = findViewById(R.id.emoji_list);
        mList.setItemsCanFocus(true);
        mList.setAdapter(mCells);
        mList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(final AbsListView view, final int state) {
                if (state != SCROLL_STATE_IDLE) dismissTones();
            }

            @Override
            public void onScroll(final AbsListView view, final int first, final int visible,
                    final int total) {
                onScrolled(first);
            }
        });
        mTabScroller = findViewById(R.id.emoji_tabs_scroller);
        addTabs(findViewById(R.id.emoji_tabs));

        // deleteKey depends only on OnTouchListener.
        mDeleteKey = findViewById(R.id.emoji_keyboard_delete);
        mDeleteKey.setBackground(floating());
        mDeleteKey.setTag(Constants.CODE_DELETE);
        mDeleteKey.setOnTouchListener(mDeleteKeyOnTouchListener);
        // Only screen readers get here, as the touch listener takes every touch.
        mDeleteKey.setOnClickListener(v -> {
            mDeleteKeyOnTouchListener.onTouchDown(v);
            mDeleteKeyOnTouchListener.onTouchUp(v);
        });

        // {@link View.OnTouchListener} is the key-press, {@link View.OnClickListener} the
        // key-release, which does not occur if the finger moves off the view. The text is set at
        // {@link #startEmojiPalettes(String,KeyVisualAttributes,KeyboardIconsSet)}.
        mAlphabetKey = findViewById(R.id.emoji_keyboard_alphabet_left);
        mAlphabetKey.setBackground(floating());
        mAlphabetKey.setContentDescription(getContext().getString(R.string.flow_emoji_letters));
        mAlphabetKey.setOnTouchListener(this);
        mAlphabetKey.setOnClickListener(this);
    }

    /** A key floating over the list. Android's own shadows are too faint to lift it off the emoji. */
    private Drawable floating() {
        final float dp = getResources().getDisplayMetrics().density;
        final float round = 100 * dp;
        final ShapeDrawable shadow = new ShapeDrawable(new RoundRectShape(
                new float[] {round, round, round, round, round, round, round, round}, null, null));
        shadow.getPaint().setColor(0xFF000000);
        shadow.getPaint().setShadowLayer(5 * dp, 0, 3 * dp, 0xA6000000);
        return new LayerDrawable(new Drawable[] {
                shadow, getContext().getDrawable(R.drawable.flow_emoji_float)});
    }

    private void addTabs(final LinearLayout column) {
        final TypedArray icons = getContext().obtainStyledAttributes(null,
                R.styleable.EmojiPalettesView, R.attr.emojiPalettesViewStyle,
                R.style.EmojiPalettesView);
        // The icons carry their own strength: faint, and strong when selected.
        final ColorStateList tint = ColorStateList.valueOf(mTextColor);
        for (int i = 0; i < SECTIONS; i++) {
            final int section = i;
            final ImageView tab = new ImageView(getContext());
            tab.setImageResource(ICONS[i] == 0 ? R.drawable.flow_ic_emoji_people
                    : icons.getResourceId(ICONS[i], 0));
            tab.setImageTintList(tint);
            tab.setScaleType(ImageView.ScaleType.CENTER);
            tab.setBackgroundResource(R.drawable.flow_emoji_tab);
            tab.setContentDescription(getContext().getString(DESCRIPTIONS[i]));
            tab.setOnClickListener(v -> {
                feedback();
                goTo(section);
            });
            mTabs[i] = tab;
            column.addView(tab, new LayoutParams(LayoutParams.MATCH_PARENT, 0));
        }
        icons.recycle();
    }

    /**
     * The tabs share the height if that leaves each big enough to hit. If not, they scroll, and the
     * last one in view, above the ABC key, is cut in half to show it.
     */
    private void sizeTabs() {
        final float dp = getResources().getDisplayMetrics().density;
        final int height = Math.round(EmojiRows.tabHeight(
                (listHeight() - mTabScroller.getPaddingBottom()) / dp, SECTIONS) * dp);
        for (final ImageView tab : mTabs) {
            tab.getLayoutParams().height = height;
            tab.requestLayout();
        }
    }

    private int listHeight() {
        return mPanelHeight - getResources().getDimensionPixelSize(
                R.dimen.config_suggestions_strip_height);
    }

    /** To a section's first emoji. */
    private void goTo(final int section) {
        if (mRows == null) return;
        dismissTones();
        if (section == RECENT) refreshRecent();
        mList.smoothScrollBy(0, 0); // stops a fling
        mGoingTo = mRows.startOf(section);
        mList.setSelectionFromTop(mGoingTo, 0);
        select(section);
    }

    private void onScrolled(final int first) {
        if (mRows == null || mList.getChildCount() == 0) return;
        if (mGoingTo >= 0) {
            if (first != mGoingTo) return; // still laid out as before
            mGoingTo = -1;
        }
        // A row counts as gone when most of it is.
        final View top = mList.getChildAt(0);
        final int section = mRows.sectionAt(top.getBottom() < top.getHeight() / 3 ? first + 1 : first);
        if (section == mSection) return;
        select(section);
        AudioAndHapticFeedbackManager.getInstance().performCursorTickHapticFeedback();
    }

    private void select(final int section) {
        mSection = section;
        for (int i = 0; i < SECTIONS; i++) mTabs[i].setSelected(i == section);
        showTab(true);
    }

    /** Scrolls the tabs, if they need it, so that the selected one is in view. */
    private void showTab(final boolean smoothly) {
        if (mOpening) return; // onLayout does it
        final ImageView tab = mTabs[mSection];
        // Its neighbours stay in view too.
        final int slack = tab.getHeight();
        final int y = mTabScroller.getScrollY();
        final int least = tab.getBottom() + slack
                - (mTabScroller.getHeight() - mTabScroller.getPaddingBottom());
        final int most = tab.getTop() - slack;
        if (y <= most && y >= least) return;
        final int to = Math.max(0, y > most ? most : least);
        if (smoothly) mTabScroller.smoothScrollTo(0, to); else mTabScroller.scrollTo(0, to);
    }

    private void buildRows() {
        final int[] sizes = new int[SECTIONS];
        final int[] columns = new int[SECTIONS];
        for (int s = 0; s < SECTIONS; s++) {
            sizes[s] = s == RECENT ? mRecent.size() : s == TEXT ? mText.length
                    : mSet.group(EmojiSet.GROUPS.get(s - 1)).size();
            columns[s] = s == TEXT ? mTextColumns : mColumns;
        }
        mRows = new EmojiRows(sizes, columns);
        mCells.notifyDataSetChanged();
    }

    /** The recent emoji only change while they are out of sight, and what is in sight stays put. */
    private void refreshRecent() {
        if (mSet == null || mRows == null) return;
        final int first = mList.getFirstVisiblePosition();
        final View top = mList.getChildAt(0);
        final int before = mRows.startOf(SMILEYS);
        mRecent = mChoices.recent();
        buildRows();
        final int moved = mRows.startOf(SMILEYS) - before;
        if (moved == 0 || top == null) return;
        mGoingTo = first + moved;
        mList.setSelectionFromTop(mGoingTo, top.getTop());
    }

    /** The emoji used most, as many as fit beside the search box. They stay until the panel closes. */
    private void showFrequent(final EmojiIndex index) {
        mFrequent.removeAllViews();
        final float dp = getResources().getDisplayMetrics().density;
        final int room = mPanelWidth - Math.round((112 + 8 + 4 + 4) * dp);
        final int fits = Math.max(1, (int) (room / (44 * dp)));
        for (final String text : mChoices.frequent(fits, index.search.popular(2 * fits))) {
            final EmojiCell cell = newCell();
            bind(cell, text, text, mSet.of(text), 24 * dp);
            mFrequent.addView(cell, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        }
    }

    /** How wide the search box is, for {@link EmojiSearchBar} to grow it from there. */
    public int searchBoxWidth() {
        return mSearchBox == null ? 0 : mSearchBox.getWidth();
    }

    /** What a tap on the search box does. */
    public void setSearchOpener(final Runnable opener) {
        mSearchOpener = opener;
    }

    /** Whether what is typed in this field may be kept: not in password and private fields. */
    public void setMayRemember(final BooleanSupplier mayRemember) {
        mMayRemember = mayRemember;
    }

    public void setKeyboardActionListener(final KeyboardActionListener listener) {
        mKeyboardActionListener = listener;
        mDeleteKeyOnTouchListener.setKeyboardActionListener(listener);
    }

    public void startEmojiPalettes(final String switchToAlphaLabel,
                                   final KeyVisualAttributes keyVisualAttr,
                                   final KeyboardIconsSet iconSet) {
        final int deleteIconResId = iconSet.getIconResourceId(KeyboardIconsSet.NAME_DELETE_KEY);
        if (deleteIconResId != 0) {
            mDeleteKey.setImageResource(deleteIconResId);
        }
        final KeyDrawParams params = new KeyDrawParams();
        params.updateParams(getResources().getDimensionPixelSize(
                R.dimen.config_suggestions_strip_height), keyVisualAttr);
        mAlphabetKey.setText(switchToAlphaLabel);
        final int label = dev.flowtype.ime.KeyboardStyle.functionKeyTextColor(getContext());
        mAlphabetKey.setTextColor(label);
        mDeleteKey.setImageTintList(ColorStateList.valueOf(label));
        mAlphabetKey.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        mAlphabetKey.setTypeface(params.mTypeface);

        measurePanel(); // the user may have resized the keyboard
        requestLayout();
        final float dp = getResources().getDisplayMetrics().density;
        final int width = mPanelWidth - getResources().getDimensionPixelSize(
                R.dimen.flow_emoji_tabs_width);
        mColumns = Math.max(4, Math.round(width / (58 * dp)));
        mTextColumns = Math.max(2, Math.round(width / (96 * dp)));
        mCellHeight = Math.round(Math.max(46 * dp, Math.min(56 * dp, (float) width / mColumns)));
        sizeTabs();
        mOpening = true;
        mRecent = mChoices.recent();
        int section = mPrefs.getInt(PREF_SECTION, SMILEYS);
        if (section < 0 || section >= SECTIONS || (section == RECENT && mRecent.isEmpty())) {
            section = SMILEYS;
        }
        mSection = section;
        final int opened = section;
        EmojiIndex.get(getContext(), index -> {
            mSet = index.set;
            buildRows();
            showFrequent(index);
            goTo(opened);
        });
    }

    public void stopEmojiPalettes() {
        dismissTones();
        if (mRows == null) return;
        mPrefs.edit().putInt(PREF_SECTION, mSection).apply();
        mRows = null;
        mCells.notifyDataSetChanged();
        mFrequent.removeAllViews();
    }

    private void dismissTones() {
        if (mTones != null) mTones.dismiss();
        mTones = null;
    }

    private void feedback() {
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                Constants.CODE_UNSPECIFIED, this);
    }

    private void type(final String text) {
        if (mMayRemember.getAsBoolean()) {
            mChoices.used(text);
            if (mSection != RECENT) refreshRecent();
        }
        final int first = text.codePointAt(0);
        final boolean single = text.length() == Character.charCount(first);
        final int code = single ? first : Constants.CODE_OUTPUT_TEXT;
        mKeyboardActionListener.onPressKey(code, 0 /* repeatCount */, true /* isSinglePointer */);
        if (single) {
            mKeyboardActionListener.onCodeInput(code, NOT_A_COORDINATE, NOT_A_COORDINATE,
                    false /* isKeyRepeat */);
        } else {
            mKeyboardActionListener.onTextInput(text);
        }
        mKeyboardActionListener.onReleaseKey(code, false /* withSliding */);
    }

    /** The key-press of the ABC key. */
    @Override
    public boolean onTouch(final View v, final MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mKeyboardActionListener.onPressKey(Constants.CODE_ALPHA_FROM_EMOJI,
                    0 /* repeatCount */, true /* isSinglePointer */);
        }
        // It's important to return false here. Otherwise, {@link #onClick} and touch-down visual
        // feedback stop working.
        return false;
    }

    /** The key-release of the ABC key. */
    @Override
    public void onClick(final View v) {
        mKeyboardActionListener.onCodeInput(Constants.CODE_ALPHA_FROM_EMOJI, NOT_A_COORDINATE,
                NOT_A_COORDINATE, false /* isKeyRepeat */);
        mKeyboardActionListener.onReleaseKey(Constants.CODE_ALPHA_FROM_EMOJI,
                false /* withSliding */);
    }

    private EmojiCell newCell() {
        return new EmojiCell(getContext(), mTextColor, mDimColor);
    }

    /** Shows [shown] in a cell; a tap types [typed]. [emoji] is null for a text smiley. */
    private void bind(final EmojiCell cell, final String shown, final String typed,
            final EmojiSet.Emoji emoji, final float textPx) {
        cell.show(shown, emoji, textPx);
        cell.castShadow(emoji != null || shown.codePointAt(0) >= 0x80);
        cell.setOnClickListener(v -> type(typed));
        if (emoji == null || emoji.tones.isEmpty()) {
            cell.setOnLongClickListener(null);
            cell.setLongClickable(false);
            return;
        }
        cell.setOnLongClickListener(v -> {
            feedback();
            dismissTones();
            mTones = EmojiCell.offerTones(v, emoji, mTextColor, mDimColor, chosen -> {
                if (mMayRemember.getAsBoolean()) mChoices.chooseTone(emoji, chosen);
                type(chosen);
                mCells.notifyDataSetChanged();
            });
            return true;
        });
    }

    /** The rows of the list. */
    private final class Cells extends BaseAdapter {
        @Override
        public int getCount() {
            return mRows == null ? 0 : mRows.size();
        }

        @Override
        public Object getItem(final int position) {
            return mRows.get(position);
        }

        @Override
        public long getItemId(final int position) {
            return position;
        }

        /** The kinds of rows, with the text smileys' rows, which have fewer cells, as one more. */
        @Override
        public int getViewTypeCount() {
            return EmojiRows.Kind.values().length + 1;
        }

        @Override
        public int getItemViewType(final int position) {
            final EmojiRows.Row row = mRows.get(position);
            return row.kind == EmojiRows.Kind.EMOJI && row.section == TEXT
                    ? EmojiRows.Kind.values().length : row.kind.ordinal();
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(final int position) {
            return false; // the cells are, not their rows
        }

        @Override
        public View getView(final int position, final View old, final ViewGroup parent) {
            final EmojiRows.Row row = mRows.get(position);
            switch (row.kind) {
                case SEPARATOR: return separator(row.section, old);
                case EMPTY: return empty(old);
                case END: return end(old);
                default: return cells(row, (LinearLayout) old);
            }
        }

        private View separator(final int section, final View old) {
            final float dp = getResources().getDisplayMetrics().density;
            FrameLayout view = (FrameLayout) old;
            if (view == null) {
                view = new FrameLayout(getContext());
                final View line = new View(getContext());
                line.setBackgroundColor((mDimColor & 0x00FFFFFF) | 0x59000000);
                final FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp)), Gravity.CENTER);
                at.setMargins(Math.round(14 * dp), 0, Math.round(14 * dp), 0);
                view.addView(line, at);
                view.setLayoutParams(new AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.round(17 * dp)));
                dev.flowtype.ime.ScreenReader.heading(view);
            }
            view.setContentDescription(getContext().getString(DESCRIPTIONS[section]));
            return view;
        }

        private View empty(final View old) {
            if (old != null) return old;
            final TextView view = new TextView(getContext());
            view.setText(R.string.flow_emoji_none_recent);
            view.setTextColor(mDimColor);
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            view.setGravity(Gravity.CENTER);
            view.setLayoutParams(new AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, mCellHeight));
            return view;
        }

        /** Room for the floating keys, and enough for the last section to reach the top. */
        private View end(final View old) {
            final View view = old != null ? old : new View(getContext());
            final int keys = getResources().getDimensionPixelSize(R.dimen.flow_emoji_gutter);
            view.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.max(keys, listHeight() - mRows.rowsIn(TEXT) * mCellHeight)));
            view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            return view;
        }

        private View cells(final EmojiRows.Row row, final LinearLayout old) {
            final int columns = row.section == TEXT ? mTextColumns : mColumns;
            LinearLayout view = old;
            // The panel may have another width than when this row was made.
            if (view == null || view.getChildCount() != columns
                    || view.getLayoutParams().height != mCellHeight) {
                view = new LinearLayout(getContext());
                for (int i = 0; i < columns; i++) {
                    view.addView(newCell(), new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
                }
                view.setLayoutParams(new AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, mCellHeight));
            }
            for (int i = 0; i < columns; i++) {
                final EmojiCell cell = (EmojiCell) view.getChildAt(i);
                cell.setVisibility(i < row.count ? VISIBLE : INVISIBLE);
                if (i < row.count) fill(cell, row.section, row.from + i);
            }
            return view;
        }

        private void fill(final EmojiCell cell, final int section, final int place) {
            final EmojiSet.Emoji emoji;
            final String shown;
            if (section == TEXT) {
                emoji = null;
                shown = mText[place];
            } else if (section == RECENT) {
                shown = mRecent.get(place);
                emoji = mSet.of(shown);
            } else {
                emoji = mSet.group(EmojiSet.GROUPS.get(section - 1)).get(place);
                shown = mChoices.inChosenTone(emoji);
            }
            // Text smileys are wider than an emoji of the same text size.
            final boolean letters = emoji == null && shown.codePointAt(0) < 0x80;
            final float dp = getResources().getDisplayMetrics().density;
            bind(cell, shown, section == TEXT ? shown + " " : shown, emoji, (letters ? 19 : 33) * dp);
        }
    }

    private static class DeleteKeyOnTouchListener implements OnTouchListener {
        private KeyboardActionListener mKeyboardActionListener =
                KeyboardActionListener.EMPTY_LISTENER;

        public void setKeyboardActionListener(final KeyboardActionListener listener) {
            mKeyboardActionListener = listener;
        }

        @Override
        public boolean onTouch(final View v, final MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    onTouchDown(v);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    final float x = event.getX();
                    final float y = event.getY();
                    if (x < 0.0f || v.getWidth() < x || y < 0.0f || v.getHeight() < y) {
                        // Stop generating key events once the finger moves away from the view area.
                        onTouchCanceled(v);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    onTouchUp(v);
                    return true;
            }
            return false;
        }

        private void onTouchDown(final View v) {
            mKeyboardActionListener.onPressKey(Constants.CODE_DELETE,
                    0 /* repeatCount */, true /* isSinglePointer */);
            v.setPressed(true /* pressed */);
        }

        private void onTouchUp(final View v) {
            mKeyboardActionListener.onCodeInput(Constants.CODE_DELETE,
                    NOT_A_COORDINATE, NOT_A_COORDINATE, false /* isKeyRepeat */);
            mKeyboardActionListener.onReleaseKey(Constants.CODE_DELETE, false /* withSliding */);
            v.setPressed(false /* pressed */);
        }

        private void onTouchCanceled(final View v) {
            v.setPressed(false);
        }
    }
}
