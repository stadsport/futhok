package dev.flowtype.ime;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

import com.android.inputmethod.latin.R;

import java.util.ArrayList;
import java.util.List;

/**
 * The keyboard placement editor: covers the screen, outlines the keyboard and lets the user drag
 * its top edge (height), its side edges (width) or its middle (position). Each drag is applied
 * when the finger lifts, so the real keyboard redraws under the outline. Done and Reset sit
 * above the keyboard. The width grips sit just inside the side edges, and the editor asks the
 * system to keep its back gesture off them: with gesture navigation, a drag that starts at the
 * screen edge is otherwise taken as Back.
 *
 * <p>A button left of the middle centres the keyboard sideways, and one right of it opens the settings.
 * Report a Problem sits in the keyboard's bottom right corner.
 *
 * <p>The Keys button in the middle swaps to the letters keyboard's keys: their widths, and
 * removing and moving keys ({@link KeyEditor}).
 */
public final class PlacementEditorView extends View {
    /** What the editor needs from the keyboard. Rectangles are in this view's coordinates. */
    public interface Host {
        /** Where the keyboard (suggestion strip and keys) is now. */
        RectF keyboardRect();
        /** The lowest the keyboard may go: above the navigation bar. */
        int bottomEdge();
        /** Smallest and largest total height (strip and keys). */
        int minHeight();
        int maxHeight();
        int minWidth();
        void onRectChosen(RectF rect);
        void onReset();
        void onDone();
        /** Closes the editor and opens FlowType's settings. */
        void onSettings();
        /** Closes the editor and opens the settings on Report a Problem. */
        void onReport();
        /** The letters keyboard's keys, for the key mode; null if there is none. */
        Keys keys();
        /** The key mode was swapped in (true) or out; the host shows the letters keyboard. */
        void onKeysMode(boolean on);
        void onKeyEditsChosen(KeyWidths.Edits edits);
        /** The angle of the split keyboard's halves in degrees, or -1 if there are none to turn. */
        int tilt();
        /** Turns the halves: while the slider moves, and then once with [chosen] to keep it. */
        void onTilt(int degrees, boolean chosen);
    }

    /** The letters keyboard as the key mode needs it. */
    public static final class Keys {
        /** Each row as the layout placed it, in keyboard coordinates. */
        public final List<KeyWidths.Row> rows;
        /** The width key width changes are fractions of. */
        public final float keyboardWidth;
        /** Where the keyboard's origin is in this view. */
        public final float originX, originY;
        /** The gaps around each key, inside its slot. */
        public final float horizontalGap, verticalGap;
        /** The user's changes now. */
        public final KeyWidths.Edits edits;
        /** The extra keys there are now (KeyWidths.EXTRAS), and how wide one is among the keys. */
        public final List<String> offered;
        public final float guestWidth;
        /** The keyboard's icons, so a key looks here as it does there; may be null. */
        public final Icons icons;

        /** A key's icon as the keyboard draws it, or null if it shows a label. */
        public interface Icons {
            android.graphics.drawable.Drawable icon(KeyWidths.Item item);
        }

        public Keys(List<KeyWidths.Row> rows, float keyboardWidth, float originX, float originY,
                float horizontalGap, float verticalGap, KeyWidths.Edits edits) {
            this(rows, keyboardWidth, originX, originY, horizontalGap, verticalGap, edits,
                    java.util.Collections.<String>emptyList(), keyboardWidth / 10, null);
        }

        public Keys(List<KeyWidths.Row> rows, float keyboardWidth, float originX, float originY,
                float horizontalGap, float verticalGap, KeyWidths.Edits edits,
                List<String> offered, float guestWidth, Icons icons) {
            this.offered = offered;
            this.guestWidth = guestWidth;
            this.icons = icons;
            this.rows = rows;
            this.keyboardWidth = keyboardWidth;
            this.originX = originX;
            this.originY = originY;
            this.horizontalGap = horizontalGap;
            this.verticalGap = verticalGap;
            this.edits = edits;
        }
    }

    private static final int NONE = 0, MOVE = 1, TOP = 2, LEFT = 4, RIGHT = 8, TILT = 16;
    /** The keyboard theme's accent (KeyboardStyle). */
    private final int mAccent, mOnAccent;
    /** How far inside the side edges the width grips are drawn, and how far in they can be grabbed. */
    static final float SIDE_GRIP_INSET_DP = 16;
    static final float SIDE_GRAB_DP = 44;
    /** Height of the strip at each side kept from the back gesture (the system allows 200 dp). */
    private static final float EXCLUSION_HEIGHT_DP = 200;
    /** The round buttons beside the middle: their radius, and how far their middle is from it. */
    static final float ROUND_BUTTON_DP = 22;
    static final float ROUND_BUTTON_AWAY_DP = 58;

    private final Host mHost;
    private final float mDp;
    private final Paint mScrim = new Paint();
    private final Paint mFill = new Paint();
    private final Paint mOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mButton = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mAccentButton = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final RectF mDone = new RectF();
    private final RectF mReset = new RectF();
    private final RectF mModeButton = new RectF();
    private final RectF mPill = new RectF();
    private final RectF mCentreAcross = new RectF();
    private final RectF mSettings = new RectF();
    private final RectF mReport = new RectF();
    private final android.graphics.drawable.Drawable mSettingsIcon;
    /** The slider that turns the split keyboard's halves, and where its track runs. */
    private final RectF mTiltPill = new RectF();
    private int mTilt = -1;
    private final Paint mIcon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mIconBar = new RectF();
    private final RectF mNode = new RectF();
    private final Nodes mNodes;
    private int mDrag = NONE;
    private float mLastX, mLastY;

    private boolean mKeysMode;
    private final KeyEditor mKeyEditor;

    public PlacementEditorView(Context context, Host host) {
        super(context);
        mHost = host;
        mDp = context.getResources().getDisplayMetrics().density;
        mAccent = KeyboardStyle.keyAccentColor(context);
        mScrim.setColor(0x99000000);
        mFill.setColor((mAccent & 0x00FFFFFF) | 0x33000000);
        mOutline.setColor(mAccent);
        mOutline.setStyle(Paint.Style.STROKE);
        mOutline.setStrokeWidth(2 * mDp);
        mHandle.setColor(mAccent);
        mHandle.setStrokeCap(Paint.Cap.ROUND);
        mHandle.setStrokeWidth(5 * mDp);
        mButton.setColor(0xFF212020);
        mAccentButton.setColor(mAccent);
        mOnAccent = KeyboardStyle.onKeyAccentColor(context);
        mText.setTextSize(16 * mDp);
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setFakeBoldText(true);
        mHint.setColor(0xFFD9D9D9);
        mHint.setTextSize(14 * mDp);
        mHint.setTextAlign(Paint.Align.CENTER);
        mIcon.setStrokeWidth(2 * mDp);
        mIcon.setStrokeCap(Paint.Cap.ROUND);
        ScreenReader.namePane(this, R.string.flow_placement_title);
        mSettingsIcon = context.getDrawable(R.drawable.flow_ic_settings);
        mNodes = new Nodes();
        androidx.core.view.ViewCompat.setAccessibilityDelegate(this, mNodes);
        mKeyEditor = new KeyEditor(this, new KeyEditor.Callbacks() {
            @Override
            public void onEditsChosen(KeyWidths.Edits edits) {
                mHost.onKeyEditsChosen(edits);
            }

            @Override
            public void onHandlesMoved() {
                updateGestureExclusion();
            }
        });
    }

    /** Opening the editor starts on the whole keyboard, whatever was shown when it closed. */
    public void onOpened() {
        mKeysMode = false;
        mDrag = NONE;
        mKeyEditor.reset();
    }

    /** Takes the keyboard's current rectangle (and keys, in the key mode) after it changes. */
    public void sync() {
        if ((mDrag == NONE || mDrag == TILT) && !mKeyEditor.isBusy()) {
            mRect.set(mHost.keyboardRect());
            if (mDrag == NONE) mTilt = mHost.tilt();
            if (mKeysMode) mKeyEditor.sync(mHost.keys(), mRect);
            updateGestureExclusion();
            invalidate();
        }
    }

    /** Keeps the system's back gesture off the width grips and the selected key's handles. */
    private void updateGestureExclusion() {
        List<Rect> rects = new ArrayList<>();
        for (int[] b : sideGrabBounds(mRect.left, mRect.top, mRect.right, mRect.bottom, mDp)) {
            rects.add(new Rect(b[0], b[1], b[2], b[3]));
        }
        if (mKeysMode) mKeyEditor.addHandleRects(rects);
        setSystemGestureExclusionRects(rects);
    }

    /**
     * The strips along each side of the keyboard, centred on the grips, where a drag changes the
     * width: {left, top, right, bottom} for the left side, then the right. None for no keyboard.
     */
    static int[][] sideGrabBounds(float left, float top, float right, float bottom, float dp) {
        if (right <= left || bottom <= top) return new int[0][];
        float half = Math.min(bottom - top, EXCLUSION_HEIGHT_DP * dp) / 2;
        float cy = (top + bottom) / 2;
        int t = Math.round(cy - half), b = Math.round(cy + half);
        int grab = Math.round(SIDE_GRAB_DP * dp);
        int l = Math.round(left), r = Math.round(right);
        return new int[][] {{l, t, l + grab, b}, {r - grab, t, r, b}};
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        updateGestureExclusion();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawRect(0, 0, getWidth(), getHeight(), mScrim);
        float cx = mRect.centerX(), cy = mRect.centerY();
        String hint;
        boolean keys = mKeysMode && mKeyEditor.hasKeys();
        if (keys) {
            mKeyEditor.draw(canvas);
            hint = mKeyEditor.hint();
        } else {
            canvas.drawRect(mRect, mFill);
            canvas.drawRect(mRect, mOutline);
            float grab = 28 * mDp;
            // Top edge: height.
            canvas.drawLine(cx - grab, mRect.top, cx + grab, mRect.top, mHandle);
            // Side edges: width. Grips just inside the edges, away from the back-gesture zone.
            float inset = SIDE_GRIP_INSET_DP * mDp;
            canvas.drawLine(mRect.left + inset, cy - grab, mRect.left + inset, cy + grab, mHandle);
            canvas.drawLine(mRect.right - inset, cy - grab, mRect.right - inset, cy + grab, mHandle);
            // Middle: move.
            float arm = 14 * mDp;
            canvas.drawLine(cx - arm, cy, cx + arm, cy, mHandle);
            canvas.drawLine(cx, cy - arm, cx, cy + arm, mHandle);
            if (!mKeysMode) {
                drawCentreButton(canvas, cx, cy);
                drawSettingsButton(canvas, cx, cy);
                if (mTilt >= 0) drawTiltSlider(canvas, cx);
                drawReportButton(canvas);
            } else {
                mReport.setEmpty();
            }
            hint = mKeysMode ? "Switch to the letters to change keys"
                    : "Drag the sides for width, the top for height, the middle to move";
        }

        // Buttons above the keyboard, or inside its top if there is no room.
        float bw = 104 * mDp, bh = 44 * mDp, gap = 12 * mDp;
        // In the key mode the tray of removed keys is right above the keyboard.
        float by = (keys ? mKeyEditor.top() - 16 * mDp : mRect.top - 24 * mDp) - bh;
        if (by < 8 * mDp) by = mRect.top + 24 * mDp;
        mModeButton.set(cx - bw / 2, by, cx + bw / 2, by + bh);
        mReset.set(mModeButton.left - gap - bw, by, mModeButton.left - gap, by + bh);
        mDone.set(mModeButton.right + gap, by, mModeButton.right + gap + bw, by + bh);
        drawButton(canvas, mReset, resetLabel(), mButton);
        drawButton(canvas, mModeButton, modeLabel(), mButton);
        drawButton(canvas, mDone, string(R.string.flow_placement_done), mAccentButton);
        float hy = by - 20 * mDp;
        if (hy > 40 * mDp) {
            // On a dark pill, so it reads over any app.
            float half = mHint.measureText(hint) / 2 + 16 * mDp;
            float cxHint = Math.max(half, Math.min(getWidth() - half, cx));
            mPill.set(cxHint - half, hy - 26 * mDp, cxHint + half, hy + 10 * mDp);
            canvas.drawRoundRect(mPill, mPill.height() / 2, mPill.height() / 2, mButton);
            canvas.drawText(hint, cxHint, hy, mHint);
        }
    }

    /** A round button beside the move handle, faint when the keyboard is centred already. */
    private void drawCentreButton(Canvas canvas, float cx, float cy) {
        float r = ROUND_BUTTON_DP * mDp, away = ROUND_BUTTON_AWAY_DP * mDp;
        mCentreAcross.set(cx - away - r, cy - r, cx - away + r, cy + r);
        boolean across = Math.abs(centredX() - mRect.left) >= 1;
        float s = 9 * mDp;
        // Two bars, one above the other, on an upright centre line.
        float x = mCentreAcross.centerX();
        startIcon(canvas, mCentreAcross, across);
        canvas.drawLine(x, cy - s, x, cy + s, mIcon);
        bar(canvas, x - s, cy - 0.65f * s, x + s, cy - 0.15f * s);
        bar(canvas, x - 0.6f * s, cy + 0.15f * s, x + 0.6f * s, cy + 0.65f * s);
    }

    /** Whether the settings button is clear of the width grip, on a keyboard this wide. */
    static boolean settingsFit(float width, float dp) {
        return width / 2 >= (ROUND_BUTTON_AWAY_DP + ROUND_BUTTON_DP + SIDE_GRIP_INSET_DP + 8) * dp;
    }

    /** A round button with a gear, on the other side of the move handle. */
    private void drawSettingsButton(Canvas canvas, float cx, float cy) {
        mSettings.setEmpty();
        if (!settingsFit(mRect.width(), mDp)) return;
        float r = ROUND_BUTTON_DP * mDp, x = cx + ROUND_BUTTON_AWAY_DP * mDp;
        mSettings.set(x - r, cy - r, x + r, cy + r);
        canvas.drawOval(mSettings, mButton);
        int half = Math.round(11 * mDp), left = Math.round(x) - half, top = Math.round(cy) - half;
        mSettingsIcon.setBounds(left, top, left + 2 * half, top + 2 * half);
        mSettingsIcon.draw(canvas);
    }

    /**
     * Where Report a Problem goes: the keyboard's bottom right corner, or above the tilt slider
     * when that reaches into the corner. [width] is the button's, with its text.
     */
    static float[] placeReport(float keyboardLeft, float keyboardRight, float keyboardBottom,
            float tiltRight, float tiltTop, float width, float dp) {
        float margin = 10 * dp, height = 36 * dp;
        float right = keyboardRight - margin, bottom = keyboardBottom - margin;
        float left = Math.max(keyboardLeft + margin, right - width);
        // No slider: tiltRight is 0 or less.
        if (tiltRight > 0 && left < tiltRight + 8 * dp) bottom = tiltTop - 8 * dp;
        return new float[] {left, bottom - height, right, bottom};
    }

    private void drawReportButton(Canvas canvas) {
        String label = string(R.string.flow_placement_report);
        float[] at = placeReport(mRect.left, mRect.right, mRect.bottom, mTilt >= 0 ? mTiltPill.right : 0,
                mTiltPill.top, mHint.measureText(label) + 28 * mDp, mDp);
        mReport.set(at[0], at[1], at[2], at[3]);
        canvas.drawRoundRect(mReport, mReport.height() / 2, mReport.height() / 2, mButton);
        canvas.drawText(label, mReport.centerX(), mReport.centerY() - (mHint.ascent() + mHint.descent()) / 2, mHint);
    }

    /** Along the bottom, which stays where it is while the keyboard grows. */
    private void drawTiltSlider(Canvas canvas, float cx) {
        float bottom = mRect.bottom - 10 * mDp;
        mTiltPill.set(cx - 130 * mDp, bottom - 44 * mDp, cx + 130 * mDp, bottom);
        canvas.drawRoundRect(mTiltPill, mTiltPill.height() / 2, mTiltPill.height() / 2, mButton);
        float y = mTiltPill.centerY(), left = tiltTrackLeft(), right = tiltTrackRight();
        float x = left + (right - left) * mTilt / SplitTilt.MAX_DEGREES;
        mIcon.setColor(0xFF7A7A7A);
        canvas.drawLine(left, y, right, y, mIcon);
        canvas.drawLine(left, y, x, y, mHandle);
        canvas.drawCircle(x, y, 10 * mDp, mAccentButton);
        canvas.drawText("Tilt " + mTilt + "\u00B0", mTiltPill.left + 44 * mDp,
                y - (mHint.ascent() + mHint.descent()) / 2, mHint);
    }

    private float tiltTrackLeft() {
        return mTiltPill.left + 92 * mDp;
    }

    private float tiltTrackRight() {
        return mTiltPill.right - 24 * mDp;
    }

    /** The whole degrees for a finger at [x] on a track from [left] to [right]. */
    static int tiltAt(float x, float left, float right) {
        if (right <= left) return 0;
        return KeyboardPlacement.clampTilt(
                Math.round((x - left) / (right - left) * SplitTilt.MAX_DEGREES));
    }

    private void slideTilt(float x) {
        int degrees = tiltAt(x, tiltTrackLeft(), tiltTrackRight());
        if (degrees == mTilt) return;
        mTilt = degrees;
        mHost.onTilt(degrees, false);
        invalidate();
    }

    private void startIcon(Canvas canvas, RectF button, boolean useful) {
        canvas.drawOval(button, mButton);
        mIcon.setColor(useful ? 0xFFFFFFFF : 0xFF7A7A7A);
    }

    private void bar(Canvas canvas, float left, float top, float right, float bottom) {
        mIconBar.set(left, top, right, bottom);
        canvas.drawRoundRect(mIconBar, mDp, mDp, mIcon);
    }

    private float centredX() {
        return centred(getWidth(), mRect.width());
    }

    /** Where something of [size] starts to be in the middle of [room]. */
    static float centred(float room, float size) {
        return Math.max(0, (room - size) / 2);
    }

    private void centre() {
        mRect.offsetTo(centredX(), mRect.top);
        invalidate();
        mHost.onRectChosen(new RectF(mRect));
    }

    /**
     * What is only drawn, as nodes for screen readers: the buttons, the keyboard's size and position
     * as sliders, and the keys, whose actions do what dragging does.
     */
    private final class Nodes extends androidx.customview.widget.ExploreByTouchHelper {
        private static final int RESET = 0, MODE = 1, DONE = 2, ACROSS = 3, SETTINGS = 4, REPORT = 5;
        /** The sliders, in {@link Adjuster}'s order; and the first key. */
        private static final int SLIDERS = 10, KEYS = 100;

        Nodes() {
            super(PlacementEditorView.this);
        }

        private boolean isSlider(int id) {
            return id >= SLIDERS && id <= SLIDERS + Adjuster.UP;
        }

        private RectF bounds(int id) {
            if (id >= KEYS) {
                mKeyEditor.bounds(id - KEYS, mNode);
                return mNode;
            }
            if (isSlider(id)) return sliderBounds(id - SLIDERS);
            switch (id) {
                case RESET: return mReset;
                case MODE: return mModeButton;
                case DONE: return mDone;
                case SETTINGS: return mSettings;
                case REPORT: return mReport;
                default: return mCentreAcross;
            }
        }

        /** Where the grips are: on the top edge, at the sides, and the rest of the middle. */
        private RectF sliderBounds(int what) {
            float side = SIDE_GRAB_DP * mDp, top = 28 * mDp, middle = mRect.centerY();
            float half = ROUND_BUTTON_DP * mDp;
            switch (what) {
                case Adjuster.HEIGHT:
                    mNode.set(mRect.left, mRect.top, mRect.right, mRect.top + top);
                    break;
                case Adjuster.WIDTH:
                    mNode.set(mRect.right - side, mRect.top + top, mRect.right, mRect.bottom);
                    break;
                case Adjuster.ACROSS:
                    mNode.set(mRect.left, mRect.top + top, mRect.right - side, middle - half);
                    break;
                default:
                    mNode.set(mRect.left, middle + half, mRect.right - side, mRect.bottom);
            }
            return mNode;
        }

        private String label(int id) {
            switch (id) {
                case RESET: return resetLabel();
                case MODE: return modeLabel();
                case DONE: return string(R.string.flow_placement_done);
                case SETTINGS: return string(R.string.flow_placement_settings);
                case REPORT: return string(R.string.flow_placement_report);
                case SLIDERS + Adjuster.HEIGHT: return string(R.string.flow_placement_height);
                case SLIDERS + Adjuster.WIDTH: return string(R.string.flow_placement_width);
                case SLIDERS + Adjuster.ACROSS: return string(R.string.flow_placement_across);
                case SLIDERS + Adjuster.UP: return string(R.string.flow_placement_up);
                default: return string(R.string.flow_placement_centre);
            }
        }

        @Override
        protected int getVirtualViewAt(float x, float y) {
            for (int id : visible()) if (id < SLIDERS && bounds(id).contains(x, y)) return id;
            if (mKeysMode) {
                int key = mKeyEditor.nodeAt(x, y);
                return key < 0 ? HOST_ID : KEYS + key;
            }
            for (int id : visible()) if (bounds(id).contains(x, y)) return id;
            return HOST_ID;
        }

        private List<Integer> visible() {
            List<Integer> ids = new ArrayList<>();
            getVisibleVirtualViews(ids);
            return ids;
        }

        @Override
        protected void getVisibleVirtualViews(List<Integer> ids) {
            for (int id = 0; id <= DONE; id++) ids.add(id);
            if (mKeysMode) {
                List<Integer> keys = new ArrayList<>();
                mKeyEditor.addNodes(keys);
                for (int key : keys) ids.add(KEYS + key);
                return;
            }
            for (int what = 0; what <= Adjuster.UP; what++) ids.add(SLIDERS + what);
            ids.add(ACROSS);
            if (!mSettings.isEmpty()) ids.add(SETTINGS);
            if (!mReport.isEmpty()) ids.add(REPORT);
        }

        @Override
        protected void onPopulateNodeForVirtualView(int id,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat node) {
            Rect r = new Rect();
            bounds(id).round(r);
            if (r.isEmpty()) r.set(0, 0, 1, 1);
            node.setBoundsInParent(r);
            if (id >= KEYS) {
                populateKey(id - KEYS, node);
            } else if (isSlider(id)) {
                node.setContentDescription(label(id));
                asSlider(node, Adjuster.percent(id - SLIDERS, rect(), limits()), 100);
            } else {
                node.setClassName("android.widget.Button");
                node.setContentDescription(label(id));
                node.addAction(AccessibilityActionCompat.ACTION_CLICK);
            }
        }

        private void asSlider(androidx.core.view.accessibility.AccessibilityNodeInfoCompat node,
                int percent, int max) {
            node.setClassName("android.widget.SeekBar");
            node.setStateDescription(getContext().getString(R.string.flow_placement_percent, percent));
            node.setRangeInfo(androidx.core.view.accessibility.AccessibilityNodeInfoCompat.RangeInfoCompat
                    .obtain(androidx.core.view.accessibility.AccessibilityNodeInfoCompat.RangeInfoCompat
                            .RANGE_TYPE_INT, 0, max, percent));
            node.addAction(AccessibilityActionCompat.ACTION_SCROLL_FORWARD);
            node.addAction(AccessibilityActionCompat.ACTION_SCROLL_BACKWARD);
        }

        private void populateKey(int key,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat node) {
            KeyWidths.Item item = mKeyEditor.item(key);
            if (item == null) {
                node.setContentDescription("");
                return;
            }
            String name = com.android.inputmethod.accessibility.AccessibilityUtils.spokenLabel(
                    getContext(), item.letter ? item.label : KeyWidths.name(item));
            if (mKeyEditor.isRemoved(key)) {
                node.setClassName("android.widget.Button");
                node.setContentDescription(getContext().getString(R.string.flow_keys_removed, name));
                node.addAction(new AccessibilityActionCompat(AccessibilityActionCompat.ACTION_CLICK.getId(),
                        string(R.string.flow_keys_put_back)));
                return;
            }
            boolean inBar = mKeyEditor.isInBar(key);
            node.setContentDescription(inBar
                    ? getContext().getString(R.string.flow_keys_in_bar, name) : name);
            if (inBar) node.setClassName("android.widget.Button");
            else asSlider(node, mKeyEditor.percent(key), 200);
            node.setSelected(mKeyEditor.isSelected(key));
            node.addAction(new AccessibilityActionCompat(AccessibilityActionCompat.ACTION_CLICK.getId(), string(R.string.flow_keys_select)));
            if (!item.movable) return;
            if (inBar || mKeyEditor.mayGoInBar(key)) {
                node.addAction(new AccessibilityActionCompat(R.id.flow_action_bar,
                        string(inBar ? R.string.flow_keys_to_keys : R.string.flow_keys_to_bar)));
            }
            if (mKeyEditor.isRemovable(key)) node.addAction(new AccessibilityActionCompat(R.id.flow_action_remove, string(R.string.flow_keys_remove)));
            node.addAction(new AccessibilityActionCompat(R.id.flow_action_left, string(R.string.flow_keys_left)));
            node.addAction(new AccessibilityActionCompat(R.id.flow_action_right, string(R.string.flow_keys_right)));
        }

        @Override
        protected boolean onPerformActionForVirtualView(int id, int action, android.os.Bundle args) {
            boolean click = action == AccessibilityActionCompat.ACTION_CLICK.getId();
            int by = action == AccessibilityActionCompat.ACTION_SCROLL_FORWARD.getId() ? 1
                    : action == AccessibilityActionCompat.ACTION_SCROLL_BACKWARD.getId() ? -1 : 0;
            if (id >= KEYS) return actOnKey(id, action, click, by);
            if (isSlider(id)) {
                if (by == 0) return false;
                choose(Adjuster.step(id - SLIDERS, by, rect(), limits()));
                changed(id);
                return true;
            }
            return click && pressButton(bounds(id).centerX(), bounds(id).centerY());
        }

        private boolean actOnKey(int id, int action, boolean click, int by) {
            int key = id - KEYS;
            boolean done;
            int says;
            if (by != 0) {
                done = mKeyEditor.widen(key, by);
                says = 0;
            } else if (click && !mKeyEditor.isRemoved(key)) {
                mKeyEditor.select(key);
                done = true;
                says = 0;
            } else if (click) {
                done = mKeyEditor.removeOrPutBack(key);
                says = R.string.flow_keys_said_back;
            } else if (action == R.id.flow_action_remove) {
                done = mKeyEditor.removeOrPutBack(key);
                says = R.string.flow_keys_said_removed;
            } else if (action == R.id.flow_action_bar) {
                done = mKeyEditor.toBarOrKeys(key);
                says = R.string.flow_keys_said_moved;
            } else if (action == R.id.flow_action_left || action == R.id.flow_action_right) {
                done = mKeyEditor.move(key, action == R.id.flow_action_left ? -1 : 1);
                says = R.string.flow_keys_said_moved;
            } else {
                return false;
            }
            if (!done) says = R.string.flow_keys_said_full;
            if (says != 0) ScreenReader.say(PlacementEditorView.this, string(says));
            changed(id);
            return true;
        }

        private void changed(int id) {
            invalidateRoot();
            // As a new state, which is spoken: the size or the width in percent.
            invalidateVirtualView(id, android.view.accessibility.AccessibilityEvent
                    .CONTENT_CHANGE_TYPE_STATE_DESCRIPTION);
        }
    }

    private String string(int id) {
        return getContext().getString(id);
    }

    private String resetLabel() {
        return mKeysMode && mKeyEditor.hasKeys() ? mKeyEditor.resetLabel()
                : string(R.string.flow_placement_reset);
    }

    private String modeLabel() {
        return string(mKeysMode ? R.string.flow_placement_keyboard : R.string.flow_placement_keys);
    }

    private float[] rect() {
        return new float[] {mRect.left, mRect.top, mRect.right, mRect.bottom};
    }

    private Adjuster.Limits limits() {
        return new Adjuster.Limits(getWidth(), mHost.bottomEdge(), mHost.minWidth(), mHost.minHeight(),
                mHost.maxHeight());
    }

    private void choose(float[] r) {
        mRect.set(r[0], r[1], r[2], r[3]);
        invalidate();
        mHost.onRectChosen(new RectF(mRect));
    }

    @Override
    protected boolean dispatchHoverEvent(MotionEvent e) {
        return mNodes.dispatchHoverEvent(e) || super.dispatchHoverEvent(e);
    }

    /** Presses the button at (x, y). Returns false if there is none. */
    private boolean pressButton(float x, float y) {
        if (mDone.contains(x, y)) {
            mHost.onDone();
        } else if (mModeButton.contains(x, y)) {
            setKeysMode(!mKeysMode);
        } else if (mReset.contains(x, y)) {
            if (mKeysMode && mKeyEditor.hasKeys()) mKeyEditor.resetPressed();
            else if (!mKeysMode) mHost.onReset();
        } else if (!mKeysMode && mCentreAcross.contains(x, y)) {
            centre();
        } else if (!mKeysMode && mSettings.contains(x, y)) {
            mHost.onSettings();
        } else if (!mKeysMode && mReport.contains(x, y)) {
            mHost.onReport();
        } else {
            return false;
        }
        mNodes.invalidateRoot();
        return true;
    }

    private void drawButton(Canvas canvas, RectF r, String label, Paint bg) {
        canvas.drawRoundRect(r, r.height() / 2, r.height() / 2, bg);
        mText.setColor(bg == mAccentButton ? mOnAccent : 0xFFFFFFFF);
        canvas.drawText(label, r.centerX(), r.centerY() - (mText.ascent() + mText.descent()) / 2, mText);
    }

    /** Which part of the outline a touch grabs. */
    int hitTest(float x, float y) {
        float slop = 28 * mDp;
        if (x < mRect.left - slop || x > mRect.right + slop || y < mRect.top - slop || y > mRect.bottom + slop) {
            return NONE;
        }
        int edges = 0;
        float side = SIDE_GRAB_DP * mDp;
        if (Math.abs(y - mRect.top) <= slop) edges |= TOP;
        if (x >= mRect.left - slop && x <= mRect.left + side) edges |= LEFT;
        else if (x <= mRect.right + slop && x >= mRect.right - side) edges |= RIGHT;
        if (edges != 0) return edges;
        return mRect.contains(x, y) ? MOVE : NONE;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        boolean keys = mKeysMode && mKeyEditor.hasKeys();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (pressButton(x, y)) return true;
                mLastX = x;
                mLastY = y;
                if (keys) {
                    mKeyEditor.onDown(x, y);
                    return true;
                }
                if (!mKeysMode && mTilt >= 0 && mTiltPill.contains(x, y)) {
                    mDrag = TILT;
                    slideTilt(x);
                } else if (!mKeysMode) {
                    mDrag = hitTest(x, y);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (keys) {
                    mKeyEditor.onMove(x, y);
                } else if (mDrag == TILT) {
                    slideTilt(x);
                } else if (mDrag != NONE) {
                    drag(x - mLastX, y - mLastY);
                    mLastX = x;
                    mLastY = y;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (keys) {
                    mKeyEditor.onUp(x, y);
                } else if (mDrag == TILT) {
                    mDrag = NONE;
                    mHost.onTilt(mTilt, true);
                } else if (mDrag != NONE) {
                    mDrag = NONE;
                    mHost.onRectChosen(new RectF(mRect));
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mDrag == TILT) mHost.onTilt(mHost.tilt(), false);
                mDrag = NONE;
                mKeyEditor.onCancel();
                sync();
                return true;
            default:
                return true;
        }
    }

    private void setKeysMode(boolean on) {
        mKeysMode = on;
        mKeyEditor.reset();
        mHost.onKeysMode(on);
        sync();
    }

    /** Applies a drag of (dx, dy) to the outline, within the screen and the size limits. */
    void drag(float dx, float dy) {
        float width = getWidth(), bottom = mHost.bottomEdge();
        if (mDrag == MOVE) {
            dx = Math.max(-mRect.left, Math.min(width - mRect.right, dx));
            dy = Math.max(-mRect.top, Math.min(bottom - mRect.bottom, dy));
            mRect.offset(dx, dy);
            return;
        }
        if ((mDrag & TOP) != 0) {
            float top = mRect.top + dy;
            top = Math.max(mRect.bottom - mHost.maxHeight(), Math.min(mRect.bottom - mHost.minHeight(), top));
            mRect.top = Math.max(0, top);
        }
        if ((mDrag & LEFT) != 0) {
            mRect.left = Math.max(0, Math.min(mRect.right - mHost.minWidth(), mRect.left + dx));
        }
        if ((mDrag & RIGHT) != 0) {
            mRect.right = Math.min(width, Math.max(mRect.left + mHost.minWidth(), mRect.right + dx));
        }
    }
}
