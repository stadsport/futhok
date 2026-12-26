package dev.flowtype.ime;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The placement editor's key mode (PlacementEditorView): draws the letters keyboard's keys and the
 * bar above them, and edits them (see {@link KeyWidths}).
 *
 * <ul>
 *   <li>Touch a key to select it: it comes forward with a handle on each side, the rest fade
 *       (other letters less, as they change with it). Drag a handle to change its width. A key in
 *       the bar is as wide as its place and has no handles.
 *   <li>A key that is not a letter or the spacebar gets a remove badge; removed keys wait in the
 *       tray above the keyboard. The layout button, the way back here, can't be removed.
 *   <li>Touch and hold such a key to lift it. Over its row, the row makes room as it moves; over
 *       the bar, it snaps to the key-sized place under the finger, and a key already there changes
 *       places with it. The bar's buttons and the Globe key may go into any row of the keyboard;
 *       a key of the keyboard into its own row or the bar. Dropped on the tray, it is removed;
 *       dragged from the tray, it returns. What shows when the finger lifts is what is kept.
 * </ul>
 *
 * Keys are known by their ids, as a change may give a row other guests. Changes are handed on
 * when the finger lifts.
 */
final class KeyEditor {
    /** What the key mode needs from its view. */
    interface Callbacks {
        void onEditsChosen(KeyWidths.Edits edits);
        /** The selection or handles moved: the back-gesture exclusions may change. */
        void onHandlesMoved();
    }

    /** The keyboard theme's accent (KeyboardStyle). */
    private final int mAccent;
    /** The selected key, and those that change with it: a dark key with some accent in it. */
    private final int mSelectedFill, mLinkedFill;
    private static final int NONE = 0, LEFT = 1, RIGHT = 2;
    static final float HANDLE_GRAB_DP = 24;
    private static final float BADGE_RADIUS_DP = 11;
    private static final float TRAY_HEIGHT_DP = 44;

    private final View mView;
    private final Callbacks mCallbacks;
    private final float mDp;
    private final Paint mKeyFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mKeyLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mKeyOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPanel = new Paint();
    private final Paint mHandle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBadge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBadgeMark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTrayText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mK = new RectF();
    private final RectF mTray = new RectF();
    private final RectF mKeyboard = new RectF();
    private final List<RectF> mTrayChips = new ArrayList<>();
    /** Chip rectangles, reused from draw to draw. */
    private final List<RectF> mChipPool = new ArrayList<>();
    private final List<String> mTrayIds = new ArrayList<>();

    private PlacementEditorView.Keys mKeys;
    private KeyWidths.Edits mEdits = new KeyWidths.Edits();

    // What is shown: the changes, or while a key is lifted, the changes if it were dropped now.
    private KeyWidths.Edits mShown = mEdits;
    private List<KeyWidths.Row> mRows = new ArrayList<>();
    private Map<Integer, String> mBar = new HashMap<>();
    private final List<String> mAway = new ArrayList<>();
    private final Set<String> mKnown = new HashSet<>();
    private final Map<String, KeyWidths.Item> mExtras = new HashMap<>();
    /** The bar's places: {left edge in the keyboard, a place's width, how many}. */
    private float[] mGrid = {0, 1, 4};

    private String mSelId;
    private int mHandleDrag = NONE;
    private float mHandleStartX, mHandleStartDelta;

    // Lifting a key.
    private boolean mLifting, mPendingLift;
    private String mLiftId;
    private float mLiftX, mLiftY, mDownX, mDownY;
    private final Runnable mStartLift = this::startLift;

    /** Keys as numbers, for the screen reader's nodes. */
    private final List<String> mNodeIds = new ArrayList<>();

    KeyEditor(View view, Callbacks callbacks) {
        mView = view;
        mCallbacks = callbacks;
        mDp = view.getResources().getDisplayMetrics().density;
        mAccent = KeyboardStyle.keyAccentColor(view.getContext());
        mSelectedFill = KeyboardStyle.blend(mAccent, 0xFF1E1E1E, 0.22f);
        mLinkedFill = KeyboardStyle.blend(mAccent, 0xFF1E1E1E, 0.07f);
        mKeyLabel.setTextAlign(Paint.Align.CENTER);
        mKeyOutline.setStyle(Paint.Style.STROKE);
        mDashed.setStyle(Paint.Style.STROKE);
        mDashed.setStrokeWidth(1.5f * mDp);
        mDashed.setColor((mAccent & 0x00FFFFFF) | 0xCC000000);
        mDashed.setPathEffect(new DashPathEffect(new float[] {6 * mDp, 4 * mDp}, 0));
        mPanel.setColor(0xFF161616);
        mHandle.setColor(mAccent);
        mHandle.setStrokeCap(Paint.Cap.ROUND);
        mHandle.setStrokeWidth(5 * mDp);
        mBadge.setColor(mAccent);
        mBadgeMark.setColor(KeyboardStyle.onKeyAccentColor(view.getContext()));
        mBadgeMark.setStrokeWidth(2.5f * mDp);
        mBadgeMark.setStrokeCap(Paint.Cap.ROUND);
        mShadow.setColor(0x66000000);
        mTrayText.setColor(0x8CFFFFFF);
        mTrayText.setTextSize(13 * mDp);
    }

    /** Takes the keyboard's keys and the user's changes, keeping the selection if it is there. */
    void sync(PlacementEditorView.Keys keys, RectF keyboard) {
        if (mHandleDrag != NONE || mLifting) return;
        mKeys = keys;
        mKeyboard.set(keyboard);
        mEdits = keys != null ? keys.edits.copy() : new KeyWidths.Edits();
        mKnown.clear();
        mExtras.clear();
        if (keys != null) {
            for (KeyWidths.Row row : keys.rows) {
                for (KeyWidths.Item item : row.items) if (KeyWidths.mayGoInBar(item)) mKnown.add(item.id);
            }
            for (String id : keys.offered) mExtras.put(id, KeyWidths.extra(id, keys.guestWidth));
            KeyWidths.Row first = keys.rows.get(0);
            mGrid = KeyWidths.barGrid(first.left, first.right, keys.guestWidth);
        }
        show(mEdits);
        if (keys != null) {
            // Saved changes that don't fit this keyboard are narrowed until they do: otherwise
            // their rows show as laid out and no change to them can be made.
            KeyWidths.Edits fitted = KeyWidths.fitted(mRows, mEdits, keys.keyboardWidth);
            if (fitted != null && fitted != mEdits) {
                mEdits = fitted;
                show(mEdits);
            }
        }
        if (mSelId != null && (keys == null || isAway(mSelId) || item(mSelId) == null)) mSelId = null;
    }

    /** Works out what [edits] look like: the rows with their guests, the bar, the keys away. */
    private void show(KeyWidths.Edits edits) {
        mShown = edits;
        mAway.clear();
        if (mKeys == null) {
            mRows = new ArrayList<>();
            mBar = new HashMap<>();
            return;
        }
        mRows = KeyWidths.withGuests(mKeys.rows, edits, mKeys.offered, mKeys.guestWidth);
        mBar = KeyWidths.barPlaces(edits, mKeys.offered, mKnown, places());
        for (String id : edits.removed) {
            if (!KeyWidths.isExtra(id) && layoutItem(id) != null) mAway.add(id);
        }
        mAway.addAll(KeyWidths.extrasAway(edits, mKeys.offered, mKnown, places()));
    }

    private int places() {
        return (int) mGrid[2];
    }

    void reset() {
        cancelPendingLift();
        mLifting = false;
        mHandleDrag = NONE;
        mSelId = null;
        show(mEdits);
    }

    boolean hasKeys() {
        return mKeys != null;
    }

    boolean isBusy() {
        return mHandleDrag != NONE || mLifting;
    }

    // Keys by id

    private KeyWidths.Item layoutItem(String id) {
        for (KeyWidths.Row row : mKeys.rows) {
            int i = row.indexOf(id);
            if (i >= 0) return row.items.get(i);
        }
        return null;
    }

    /** A key of the keyboard or an extra key there is now; null for any other id. */
    private KeyWidths.Item item(String id) {
        if (mKeys == null || id == null) return null;
        KeyWidths.Item extra = mExtras.get(id);
        return extra != null ? extra : layoutItem(id);
    }

    /** The row (index into the rows shown) the key is in now, or -1. */
    private int rowOf(String id) {
        if (mShown.gone(id)) return -1;
        for (int r = 0; r < mRows.size(); r++) {
            if (mRows.get(r).indexOf(id) >= 0) return r;
        }
        return -1;
    }

    private int barPlaceOf(String id) {
        for (Map.Entry<Integer, String> e : mBar.entrySet()) if (e.getValue().equals(id)) return e.getKey();
        return -1;
    }

    private boolean isAway(String id) {
        return mAway.contains(id);
    }

    KeyWidths.Item selectedItem() {
        return item(mSelId);
    }

    /** The line above the buttons. */
    String hint() {
        if (mLifting) return "Drop it among the keys, in the bar, or on the tray to remove it";
        KeyWidths.Item s = selectedItem();
        if (s == null) return "Tap a key to resize it, hold one to move it";
        if (barPlaceOf(s.id) >= 0) return KeyWidths.name(s) + "  \u00B7  in the bar";
        float[] slot = slotOf(s.id);
        int percent = slot == null ? 100 : Math.round(100 * slot[2] / s.width);
        return KeyWidths.name(s) + "  \u00B7  " + percent + "%";
    }

    String resetLabel() {
        return selectedItem() != null && rowOf(mSelId) >= 0 ? "Reset key" : "Reset all";
    }

    /** Reset key: the selected key's width (all letters', for a letter); else everything. */
    void resetPressed() {
        KeyWidths.Item s = selectedItem();
        if (s != null && rowOf(s.id) >= 0) {
            // As near to its own width as the row has room for.
            KeyWidths.widthTowards(mRows, mEdits, entry(s), 0f, mKeys.keyboardWidth);
        } else {
            mEdits = new KeyWidths.Edits();
            mSelId = null;
        }
        show(mEdits);
        mCallbacks.onEditsChosen(mEdits.copy());
        mView.invalidate();
    }

    private static String entry(KeyWidths.Item item) {
        return item.letter ? KeyWidths.LETTERS : item.id;
    }

    // Geometry

    /** A row as shown now: each key {item index, left, width}. */
    private float[][] arranged(int r) {
        KeyWidths.Row row = mRows.get(r);
        float[][] out = KeyWidths.arrange(row, mShown, mKeys.keyboardWidth);
        if (out == null) out = KeyWidths.arrange(row, mEdits, mKeys.keyboardWidth);
        if (out == null) {
            out = KeyWidths.arrange(KeyWidths.strip(row), new KeyWidths.Edits(), mKeys.keyboardWidth);
        }
        return out == null ? new float[0][] : out;
    }

    /** A key's slot in its row, {item index, left, width}; null if it is not in a row. */
    private float[] slotOf(String id) {
        int r = rowOf(id);
        if (r < 0) return null;
        int index = mRows.get(r).indexOf(id);
        for (float[] slot : arranged(r)) if ((int) slot[0] == index) return slot;
        return null;
    }

    /** A key's visible rectangle in the view, from its slot {index, left, width}. */
    private void keyRect(int r, float[] slot, RectF out) {
        KeyWidths.Row row = mRows.get(r);
        float hg = mKeys.horizontalGap / 2, vg = mKeys.verticalGap / 2;
        out.set(mKeys.originX + slot[1] + hg, mKeys.originY + row.top + vg,
                mKeys.originX + slot[1] + slot[2] - hg,
                mKeys.originY + row.top + row.height - vg);
    }

    /** The rectangle of the bar's place [place]. */
    private void barRect(int place, RectF out) {
        float hg = mKeys.horizontalGap / 2, inset = 4 * mDp;
        float left = mKeys.originX + mGrid[0] + place * mGrid[1];
        out.set(left + hg, mKeyboard.top + inset, left + mGrid[1] - hg, keysTop() - inset);
    }

    /** Where the key is drawn; false if it is away. */
    private boolean rectOf(String id, RectF out) {
        int place = barPlaceOf(id);
        if (place >= 0) {
            barRect(place, out);
            return true;
        }
        int r = rowOf(id);
        float[] slot = slotOf(id);
        if (r < 0 || slot == null) return false;
        keyRect(r, slot, out);
        return true;
    }

    private float keysTop() {
        float top = Float.MAX_VALUE;
        for (KeyWidths.Row row : mKeys.rows) top = Math.min(top, row.top);
        return mKeys.originY + top;
    }

    /** The top of what the key mode draws above the keyboard: the tray. */
    float top() {
        return mKeyboard.top - (TRAY_HEIGHT_DP + 8) * mDp;
    }

    /** Back-gesture exclusions for the selected key's handles, which may be at the screen's edges. */
    void addHandleRects(List<Rect> rects) {
        if (mKeys == null || selectedItem() == null || rowOf(mSelId) < 0) return;
        if (!rectOf(mSelId, mK)) return;
        int grab = Math.round(HANDLE_GRAB_DP * mDp);
        rects.add(new Rect(Math.round(mK.left) - grab, Math.round(mK.top),
                Math.round(mK.left) + grab, Math.round(mK.bottom)));
        rects.add(new Rect(Math.round(mK.right) - grab, Math.round(mK.top),
                Math.round(mK.right) + grab, Math.round(mK.bottom)));
    }

    // Drawing

    void draw(Canvas canvas) {
        if (mKeys == null) return;
        KeyWidths.Item selected = mLifting ? null : selectedItem();
        // The keyboard's place: the bar, then the keys; the tray above it.
        canvas.drawRect(mKeyboard.left, mKeyboard.top, mKeyboard.right, mKeyboard.bottom, mPanel);
        drawTray(canvas);
        drawBar(canvas, selected);
        float radius = 8 * mDp;
        for (int r = 0; r < mRows.size(); r++) {
            List<KeyWidths.Item> items = mRows.get(r).items;
            for (float[] slot : arranged(r)) {
                KeyWidths.Item item = items.get((int) slot[0]);
                keyRect(r, slot, mK);
                if (mLifting && item.id.equals(mLiftId)) {
                    // Where the lifted key would land.
                    canvas.drawRoundRect(mK, radius, radius, mDashed);
                    continue;
                }
                boolean isSel = selected != null && item.id.equals(selected.id);
                boolean linked = selected != null && !isSel && selected.letter && item.letter
                        && rowOf(selected.id) >= 0;
                drawState(canvas, mK, item, selected != null, isSel, linked);
            }
        }
        if (selected != null && rectOf(selected.id, mK)) {
            if (rowOf(selected.id) >= 0) {
                float half = Math.min(mK.height() * 0.3f, 18 * mDp);
                float cy = mK.centerY();
                canvas.drawLine(mK.left, cy - half, mK.left, cy + half, mHandle);
                canvas.drawLine(mK.right, cy - half, mK.right, cy + half, mHandle);
            }
            if (KeyWidths.removable(selected)) drawBadge(canvas, mK);
        }
        if (mLifting) drawLifted(canvas);
    }

    /** A key as its state has it: plain, selected, changing with the selection, or faded. */
    private void drawState(Canvas canvas, RectF rect, KeyWidths.Item item, boolean anySelected,
            boolean isSel, boolean linked) {
        float radius = 8 * mDp;
        int fill, label;
        if (mLifting) {
            fill = 0xFF1E1E1E;
            label = 0x50FFFFFF;
        } else if (!anySelected) {
            fill = 0xFF262626;
            label = 0x8CFFFFFF;
        } else if (isSel) {
            fill = mSelectedFill;
            label = 0xFFFFFFFF;
        } else if (linked) {
            fill = mLinkedFill;
            label = 0xBBFFFFFF;
        } else {
            fill = 0xFF1C1C1C;
            label = 0x38FFFFFF;
        }
        drawKey(canvas, rect, item, fill, label);
        if (isSel || linked) {
            mKeyOutline.setColor(isSel ? mAccent : (mAccent & 0x00FFFFFF) | 0x99000000);
            mKeyOutline.setStrokeWidth((isSel ? 2 : 1) * mDp);
            canvas.drawRoundRect(rect, radius, radius, mKeyOutline);
        }
    }

    /**
     * The bar: its keys in their places, and where the suggestions go around them. While a key is
     * lifted, every free place shows.
     */
    private void drawBar(Canvas canvas, KeyWidths.Item selected) {
        int places = places();
        if (keysTop() - mKeyboard.top < 16 * mDp) return;
        boolean[] taken = new boolean[places];
        for (int place : mBar.keySet()) if (place >= 0 && place < places) taken[place] = true;
        float radius = 8 * mDp;
        if (mLifting) {
            mKeyOutline.setColor(0x30FFFFFF);
            mKeyOutline.setStrokeWidth(1 * mDp);
            for (int p = 0; p < places; p++) {
                if (taken[p]) continue;
                barRect(p, mK);
                canvas.drawRoundRect(mK, radius, radius, mKeyOutline);
            }
        } else {
            barRect(0, mK);
            float top = mK.top, bottom = mK.bottom;
            float baseline = (top + bottom) / 2 - (mTrayText.ascent() + mTrayText.descent()) / 2;
            mKeyOutline.setColor(0x26FFFFFF);
            mKeyOutline.setStrokeWidth(1 * mDp);
            for (float[] free : BarWords.usable(taken, mKeys.originX + mGrid[0], mGrid[1], 2)) {
                mK.set(free[0] + 4 * mDp, top, free[0] + free[1] - 4 * mDp, bottom);
                canvas.drawRoundRect(mK, mK.height() / 2, mK.height() / 2, mKeyOutline);
                String words = "Suggestions";
                if (mTrayText.measureText(words) < mK.width() - 16 * mDp) {
                    canvas.drawText(words, mK.centerX() - mTrayText.measureText(words) / 2, baseline,
                            mTrayText);
                }
            }
        }
        for (Map.Entry<Integer, String> at : mBar.entrySet()) {
            KeyWidths.Item item = item(at.getValue());
            if (item == null) continue;
            barRect(at.getKey(), mK);
            if (mLifting && item.id.equals(mLiftId)) {
                canvas.drawRoundRect(mK, radius, radius, mDashed);
                continue;
            }
            drawState(canvas, mK, item, selected != null,
                    selected != null && item.id.equals(selected.id), false);
        }
    }

    private void drawKey(Canvas canvas, RectF r, KeyWidths.Item item, int fill, int label) {
        float radius = 8 * mDp;
        mKeyFill.setColor(fill);
        canvas.drawRoundRect(r, radius, radius, mKeyFill);
        // The keyboard's own icon where the key has one, so every icon key looks as it does there.
        Drawable icon = mKeys.icons == null ? null : mKeys.icons.icon(item);
        if (icon != null) {
            float size = Math.min(Math.min(r.height() * 0.5f, 24 * mDp), r.width() * 0.8f);
            float w = icon.getIntrinsicWidth(), h = icon.getIntrinsicHeight();
            float scale = w > 0 && h > 0 ? size / Math.max(w, h) : 1;
            float iw = w > 0 ? w * scale : size, ih = h > 0 ? h * scale : size;
            // The spacebar's icon is a wide line: let it be as wide as it is.
            if (w > 2 * h && h > 0) {
                ih = Math.min(h, r.height() * 0.5f);
                iw = Math.min(w * ih / h, r.width() * 0.6f);
            }
            icon.setBounds(Math.round(r.centerX() - iw / 2), Math.round(r.centerY() - ih / 2),
                    Math.round(r.centerX() + iw / 2), Math.round(r.centerY() + ih / 2));
            icon.setTint((label & 0x00FFFFFF) | 0xFF000000);
            icon.setAlpha(label >>> 24);
            icon.draw(canvas);
            return;
        }
        // Dimmed by transparency, which colour emoji follow too.
        mKeyLabel.setColor(label);
        mKeyLabel.setTextSize(Math.min(r.height() * 0.42f, 22 * mDp)
                * (item.label.length() > 2 ? 0.7f : 1f));
        canvas.drawText(item.label, r.centerX(),
                r.centerY() - (mKeyLabel.ascent() + mKeyLabel.descent()) / 2, mKeyLabel);
    }

    /** The remove badge at the key's top left corner. */
    private void badgeCentre(RectF key, float[] out) {
        float r = BADGE_RADIUS_DP * mDp;
        out[0] = key.left + r * 0.35f;
        out[1] = key.top + r * 0.35f;
    }

    private final float[] mBadgeAt = new float[2];

    private void drawBadge(Canvas canvas, RectF key) {
        badgeCentre(key, mBadgeAt);
        float r = BADGE_RADIUS_DP * mDp;
        canvas.drawCircle(mBadgeAt[0], mBadgeAt[1], r, mBadge);
        canvas.drawLine(mBadgeAt[0] - r * 0.45f, mBadgeAt[1], mBadgeAt[0] + r * 0.45f,
                mBadgeAt[1], mBadgeMark);
    }

    /** Removed keys, in a tray above the keyboard; a hint when there are none. */
    private void drawTray(Canvas canvas) {
        mTray.set(mKeyboard.left + 8 * mDp, top(), mKeyboard.right - 8 * mDp,
                mKeyboard.top - 8 * mDp);
        mTrayChips.clear();
        mTrayIds.clear();
        KeyWidths.Item lifted = mLifting ? item(mLiftId) : null;
        boolean target = lifted != null && KeyWidths.removable(lifted);
        float radius = mTray.height() / 2;
        mKeyFill.setColor(0xF0161616);
        canvas.drawRoundRect(mTray, radius, radius, mKeyFill);
        mKeyOutline.setColor(target && mTray.contains(mLiftX, mLiftY) ? mAccent : 0x40FFFFFF);
        mKeyOutline.setStrokeWidth(1 * mDp);
        canvas.drawRoundRect(mTray, radius, radius, mKeyOutline);
        float x = mTray.left + 14 * mDp;
        float baseline = mTray.centerY() - (mTrayText.ascent() + mTrayText.descent()) / 2;
        // As it was when the key was lifted, so a chip stays put while its key is tried out.
        List<String> away = mLifting ? awayBeforeLift() : mAway;
        if (away.isEmpty()) {
            canvas.drawText(target ? "Drop here to remove" : "Removed keys go here", x, baseline,
                    mTrayText);
            return;
        }
        canvas.drawText("Removed", x, baseline, mTrayText);
        x += mTrayText.measureText("Removed") + 12 * mDp;
        float chipH = mTray.height() - 8 * mDp, chipW = Math.max(chipH * 1.4f, 44 * mDp);
        for (String id : away) {
            KeyWidths.Item item = item(id);
            if (item == null) continue;
            if (mChipPool.size() <= mTrayChips.size()) mChipPool.add(new RectF());
            RectF chip = mChipPool.get(mTrayChips.size());
            chip.set(x, mTray.top + 4 * mDp, x + chipW, mTray.bottom - 4 * mDp);
            if (chip.right > mTray.right - 8 * mDp) break;
            if (mLifting && id.equals(mLiftId)) canvas.drawRoundRect(chip, 8 * mDp, 8 * mDp, mDashed);
            else drawKey(canvas, chip, item, 0xFF2E2E2E, 0xCCFFFFFF);
            mTrayChips.add(chip);
            mTrayIds.add(id);
            x += chipW + 8 * mDp;
        }
    }

    private final List<String> mAwayBeforeLift = new ArrayList<>();

    private List<String> awayBeforeLift() {
        return mAwayBeforeLift;
    }

    private void drawLifted(Canvas canvas) {
        KeyWidths.Item item = item(mLiftId);
        if (item == null) return;
        float[] slot = slotOf(mLiftId);
        float w = slot != null ? slot[2] - mKeys.horizontalGap : mGrid[1] - mKeys.horizontalGap;
        KeyWidths.Row row = mKeys.rows.get(mKeys.rows.size() - 1);
        float h = row.height - mKeys.verticalGap;
        float scale = 1.1f;
        mK.set(mLiftX - w * scale / 2, mLiftY - h * scale / 2, mLiftX + w * scale / 2,
                mLiftY + h * scale / 2);
        float radius = 9 * mDp;
        mK.offset(0, 4 * mDp);
        canvas.drawRoundRect(mK, radius, radius, mShadow);
        mK.offset(0, -4 * mDp);
        drawKey(canvas, mK, item, mSelectedFill, 0xFFFFFFFF);
        mKeyOutline.setColor(mAccent);
        mKeyOutline.setStrokeWidth(2 * mDp);
        canvas.drawRoundRect(mK, radius, radius, mKeyOutline);
    }

    // Touch

    /** The key drawn at a point: in the tray, the bar or a row; null for none. */
    private String keyAt(float x, float y) {
        for (int c = 0; c < mTrayChips.size(); c++) {
            if (mTrayChips.get(c).contains(x, y)) return mTrayIds.get(c);
        }
        for (Map.Entry<Integer, String> at : mBar.entrySet()) {
            barRect(at.getKey(), mK);
            if (mK.contains(x, y) && item(at.getValue()) != null) return at.getValue();
        }
        for (int r = 0; r < mRows.size(); r++) {
            for (float[] slot : arranged(r)) {
                keyRect(r, slot, mK);
                if (mK.contains(x, y)) return mRows.get(r).items.get((int) slot[0]).id;
            }
        }
        return null;
    }

    void onDown(float x, float y) {
        if (mKeys == null) return;
        mDownX = x;
        mDownY = y;
        // From the tray: lift straight away.
        for (int c = 0; c < mTrayChips.size(); c++) {
            if (mTrayChips.get(c).contains(x, y)) {
                mLiftId = mTrayIds.get(c);
                mLiftX = x;
                mLiftY = y;
                beginLift();
                return;
            }
        }
        KeyWidths.Item selected = selectedItem();
        float grab = HANDLE_GRAB_DP * mDp;
        if (selected != null && rectOf(selected.id, mK)) {
            if (KeyWidths.removable(selected)) {
                badgeCentre(mK, mBadgeAt);
                float rr = (BADGE_RADIUS_DP + 6) * mDp;
                float dx = x - mBadgeAt[0], dy = y - mBadgeAt[1];
                if (dx * dx + dy * dy <= rr * rr) {
                    remove(selected.id);
                    return;
                }
            }
            if (rowOf(selected.id) >= 0 && y >= mK.top - grab && y <= mK.bottom + grab) {
                boolean nearLeft = nearHandle(x, mK.left, mK.left, mK.right, grab);
                boolean nearRight = nearHandle(x, mK.right, mK.left, mK.right, grab);
                if (nearLeft || nearRight) {
                    mHandleDrag = nearLeft && (!nearRight || x - mK.left < mK.right - x)
                            ? LEFT : RIGHT;
                    mHandleStartX = x;
                    Float d = mEdits.deltas.get(entry(selected));
                    mHandleStartDelta = d == null ? 0f : d;
                    return;
                }
            }
        }
        mSelId = keyAt(x, y);
        KeyWidths.Item item = selectedItem();
        if (item != null && item.movable) {
            mPendingLift = true;
            mLiftX = x;
            mLiftY = y;
            mView.postDelayed(mStartLift, ViewConfiguration.getLongPressTimeout());
        }
        mCallbacks.onHandlesMoved();
        mView.invalidate();
    }

    /**
     * Whether a touch at [x] takes hold of the handle at [edge] of a key from [left] to [right].
     * Outside the key the handle reaches [grab] far; inside, no further than a quarter of the
     * key, so that the middle half of even a narrow key selects and lifts it.
     */
    static boolean nearHandle(float x, float edge, float left, float right, float grab) {
        boolean inside = x >= left && x <= right;
        return Math.abs(x - edge) <= (inside ? Math.min(grab, (right - left) / 4) : grab);
    }

    void onMove(float x, float y) {
        if (mPendingLift) {
            float slop = ViewConfiguration.get(mView.getContext()).getScaledTouchSlop();
            if (Math.abs(x - mDownX) > slop || Math.abs(y - mDownY) > slop) cancelPendingLift();
            return;
        }
        if (mHandleDrag != NONE) {
            dragHandle(x);
            mView.invalidate();
        } else if (mLifting) {
            mLiftX = x;
            mLiftY = y;
            updateLift();
            mView.invalidate();
        }
    }

    void onUp(float x, float y) {
        cancelPendingLift();
        if (mHandleDrag != NONE) {
            mHandleDrag = NONE;
            mCallbacks.onEditsChosen(mEdits.copy());
            mCallbacks.onHandlesMoved();
        } else if (mLifting) {
            mLiftX = x;
            mLiftY = y;
            drop();
        }
    }

    void onCancel() {
        cancelPendingLift();
        mLifting = false;
        mHandleDrag = NONE;
        show(mEdits);
        mView.invalidate();
    }

    private void cancelPendingLift() {
        if (mPendingLift) mView.removeCallbacks(mStartLift);
        mPendingLift = false;
    }

    private void startLift() {
        if (!mPendingLift) return;
        mPendingLift = false;
        mLiftId = mSelId;
        beginLift();
    }

    private void beginLift() {
        mLifting = true;
        mSelId = null;
        mAwayBeforeLift.clear();
        mAwayBeforeLift.addAll(mAway);
        mView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        updateLift();
        mCallbacks.onHandlesMoved();
        mView.invalidate();
    }

    /** Whether the finger is on the keyboard, the bar or the tray: where a drop does something. */
    private boolean overTarget() {
        return mTray.contains(mLiftX, mLiftY)
                || mLiftY >= mKeyboard.top && mLiftY <= mKeyboard.bottom + 24 * mDp;
    }

    /** The changes if the lifted key were dropped where the finger is; null if it can't go there. */
    private KeyWidths.Edits dropHere() {
        KeyWidths.Item item = item(mLiftId);
        if (item == null) return null;
        int places = places();
        float kw = mKeys.keyboardWidth, gw = mKeys.guestWidth;
        if (mTray.contains(mLiftX, mLiftY)) {
            return KeyWidths.toTray(mKeys.rows, item, mEdits, mKeys.offered, mKnown, places, gw, kw);
        }
        if (mLiftY < mKeyboard.top) return null;
        if (mLiftY < keysTop()) {
            if (!KeyWidths.mayGoInBar(item)) return null;
            int place = (int) Math.floor((mLiftX - mKeys.originX - mGrid[0]) / mGrid[1]);
            place = Math.max(0, Math.min(places - 1, place));
            return KeyWidths.toBar(mEdits, item.id, place, mKeys.offered, mKnown, places);
        }
        // The row under the finger; below the last one counts as the last.
        KeyWidths.Row own = null;
        for (KeyWidths.Row row : mKeys.rows) {
            if (mLiftY >= mKeys.originY + row.top) own = row;
        }
        if (own == null || own.index == KeyWidths.NUMBER_ROW) return null;
        if (!item.guest && own.indexOf(item.id) < 0) return null; // a key stays in its own row
        // Among the others by where the finger is: before the first whose middle is past it.
        KeyWidths.Edits without = KeyWidths.lifted(mEdits, item.id, mKeys.offered, mKnown, places);
        KeyWidths.Row row = KeyWidths.withGuests(own, without, mKeys.offered, gw);
        List<Integer> seq = KeyWidths.sequence(row, without, kw);
        float[][] others = KeyWidths.arrange(row, seq, without.deltas, kw);
        if (others == null) return null;
        float fx = mLiftX - mKeys.originX;
        int k = 0, slot = 0;
        for (int e = 0; e < seq.size(); e++) {
            float centre;
            if (seq.get(e) < 0) {
                float leftEnd = slot > 0 ? others[slot - 1][1] + others[slot - 1][2] : row.left;
                float rightStart = slot < others.length ? others[slot][1] : row.right;
                centre = (leftEnd + rightStart) / 2;
            } else {
                centre = others[slot][1] + others[slot][2] / 2;
                slot++;
            }
            if (centre < fx) k = e + 1;
        }
        return KeyWidths.toRow(mKeys.rows, own, item.id, k, mEdits, mKeys.offered, mKnown, places,
                gw, kw);
    }

    /**
     * Shows the keyboard as it would be if the key were dropped now: with the key there, or as
     * it was where the key can't go.
     */
    private void updateLift() {
        KeyWidths.Edits here = dropHere();
        show(here != null ? here : mEdits);
    }

    private void drop() {
        mLifting = false;
        KeyWidths.Edits here = dropHere();
        // Where the key can't go, nothing changes: not even to a place it passed on the way.
        if (here == null || !overTarget()) {
            show(mEdits);
            mView.invalidate();
            return;
        }
        show(here);
        mEdits = here;
        mSelId = isAway(mLiftId) ? null : mLiftId;
        mCallbacks.onEditsChosen(mEdits.copy());
        mCallbacks.onHandlesMoved();
        mView.invalidate();
    }

    private boolean take(KeyWidths.Edits edits, String select) {
        if (edits == null) {
            mView.invalidate();
            return false;
        }
        mEdits = edits;
        show(mEdits);
        mSelId = select;
        mCallbacks.onEditsChosen(mEdits.copy());
        mCallbacks.onHandlesMoved();
        mView.invalidate();
        return true;
    }

    private boolean remove(String id) {
        KeyWidths.Item item = item(id);
        if (item == null) return false;
        return take(KeyWidths.toTray(mKeys.rows, item, mEdits, mKeys.offered, mKnown, places(),
                mKeys.guestWidth, mKeys.keyboardWidth), null);
    }

    /**
     * Follows a handle: outwards widens the key, inwards narrows it, as far as every row still
     * fits.
     */
    private void dragHandle(float x) {
        KeyWidths.Item item = selectedItem();
        if (item == null) return;
        String key = entry(item);
        float dx = (x - mHandleStartX) * (mHandleDrag == RIGHT ? 1 : -1);
        float want = mHandleStartDelta + dx / mKeys.keyboardWidth;
        KeyWidths.widthTowards(mRows, mEdits, key, want, mKeys.keyboardWidth);
    }

    private boolean tryDelta(String key, float delta) {
        return KeyWidths.tryWidth(mRows, mEdits, key, delta, mKeys.keyboardWidth);
    }

    // For screen readers: every key is a node, and what dragging does is an action on it.

    private int node(String id) {
        if (id == null) return -1;
        int at = mNodeIds.indexOf(id);
        if (at < 0) {
            mNodeIds.add(id);
            at = mNodeIds.size() - 1;
        }
        return at;
    }

    private String idOf(int node) {
        return node >= 0 && node < mNodeIds.size() ? mNodeIds.get(node) : null;
    }

    /** A key's node; -1 for no key. */
    int nodeAt(float x, float y) {
        return mKeys == null ? -1 : node(keyAt(x, y));
    }

    /** The bar's keys, then the keys from left to right and row by row, then the removed ones. */
    void addNodes(List<Integer> out) {
        if (mKeys == null) return;
        for (String id : mBar.values()) if (item(id) != null) out.add(node(id));
        for (int r = 0; r < mRows.size(); r++) {
            for (float[] slot : arranged(r)) out.add(node(mRows.get(r).items.get((int) slot[0]).id));
        }
        for (String id : mAway) if (item(id) != null) out.add(node(id));
    }

    KeyWidths.Item item(int node) {
        return item(idOf(node));
    }

    boolean isRemoved(int node) {
        return idOf(node) != null && isAway(idOf(node));
    }

    boolean isInBar(int node) {
        return idOf(node) != null && barPlaceOf(idOf(node)) >= 0;
    }

    /** Whether the key may go up into the bar from where it is. */
    boolean mayGoInBar(int node) {
        KeyWidths.Item item = item(node);
        return item != null && KeyWidths.mayGoInBar(item);
    }

    boolean isRemovable(int node) {
        KeyWidths.Item item = item(node);
        return item != null && KeyWidths.removable(item);
    }

    boolean isSelected(int node) {
        return idOf(node) != null && idOf(node).equals(mSelId);
    }

    /** How wide the key is, in percent of its width in the layout. */
    int percent(int node) {
        KeyWidths.Item item = item(node);
        float[] slot = item == null ? null : slotOf(item.id);
        return slot == null ? 100 : Math.round(100 * slot[2] / item.width);
    }

    void bounds(int node, RectF out) {
        out.setEmpty();
        String id = idOf(node);
        if (id == null || item(id) == null) return;
        int chip = mTrayIds.indexOf(id);
        if (chip >= 0) {
            out.set(mTrayChips.get(chip));
            return;
        }
        rectOf(id, out);
    }

    void select(int node) {
        mSelId = isSelected(node) ? null : idOf(node);
        mCallbacks.onHandlesMoved();
        mView.invalidate();
    }

    /** Wider or narrower by a twentieth of the key's own width; a letter takes all letters along. */
    boolean widen(int node, int by) {
        KeyWidths.Item item = item(node);
        if (item == null || rowOf(item.id) < 0) return false;
        Float now = mEdits.deltas.get(entry(item));
        float step = 0.05f * item.width / mKeys.keyboardWidth;
        if (!tryDelta(entry(item), (now == null ? 0f : now) + by * step)) return false;
        show(mEdits);
        mCallbacks.onEditsChosen(mEdits.copy());
        mView.invalidate();
        return true;
    }

    /** One place to the left or right: in its row, or in the bar. */
    boolean move(int node, int by) {
        KeyWidths.Item item = item(node);
        if (item == null || !item.movable) return false;
        int place = barPlaceOf(item.id);
        if (place >= 0) {
            return take(KeyWidths.toBar(mEdits, item.id, place + by, mKeys.offered, mKnown,
                    places()), null);
        }
        int r = rowOf(item.id);
        if (r < 0) return false;
        return take(KeyWidths.moved(mRows, mRows.get(r), item.id, by, mEdits, mKeys.keyboardWidth),
                null);
    }

    /** Removes the key, or puts a removed one back: a key of the keyboard in its row, another in the bar. */
    boolean removeOrPutBack(int node) {
        KeyWidths.Item item = item(node);
        if (item == null || !item.movable) return false;
        if (!isRemoved(node)) return remove(item.id);
        if (item.guest) return toBar(item);
        return take(KeyWidths.toOwnRow(mKeys.rows, item.id, mEdits, mKeys.offered, mKnown, places(),
                mKeys.guestWidth, mKeys.keyboardWidth), null);
    }

    /** Into the bar's free place nearest its middle. */
    private boolean toBar(KeyWidths.Item item) {
        int place = KeyWidths.freePlace(mBar, places() / 2, places());
        if (place < 0 || !KeyWidths.mayGoInBar(item)) return false;
        return take(KeyWidths.toBar(mEdits, item.id, place, mKeys.offered, mKnown, places()), null);
    }

    /**
     * From the keys up into the bar, or from the bar down: a key of the keyboard back to its row,
     * one of the bar's own to the end of the last row.
     */
    boolean toBarOrKeys(int node) {
        KeyWidths.Item item = item(node);
        if (item == null || isRemoved(node)) return false;
        if (!isInBar(node)) return toBar(item);
        if (!item.guest) {
            return take(KeyWidths.toOwnRow(mKeys.rows, item.id, mEdits, mKeys.offered, mKnown,
                    places(), mKeys.guestWidth, mKeys.keyboardWidth), null);
        }
        KeyWidths.Row last = mKeys.rows.get(mKeys.rows.size() - 1);
        return take(KeyWidths.toRow(mKeys.rows, last, item.id, Integer.MAX_VALUE, mEdits,
                mKeys.offered, mKnown, places(), mKeys.guestWidth, mKeys.keyboardWidth), null);
    }
}
