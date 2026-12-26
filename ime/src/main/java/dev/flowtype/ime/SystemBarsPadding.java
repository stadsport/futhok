package dev.flowtype.ime;

import android.app.ActionBar;
import android.app.Activity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;

/**
 * Keeps an activity's content clear of its action bar and the system bars. Since Android 15 apps
 * draw edge to edge; stock Android still lays a PreferenceActivity's list out below its action
 * bar, but Samsung's One UI starts it at the top of the screen, under the status bar and the
 * header, which hid the first settings. This measures where the list and the action bar are and
 * pads the content only by what is covered, so it does nothing where the system already lays it
 * out right (stock Android: the list starts at the action bar's bottom).
 */
public final class SystemBarsPadding {
    private SystemBarsPadding() {}

    /** How far content that starts at contentTop is covered by bars ending at barsBottom. */
    static int topPadding(int contentTop, int barsBottom) {
        return Math.max(0, barsBottom - contentTop);
    }

    /** How far content ending at contentBottom reaches into the bottom bar, which starts at barTop. */
    static int bottomPadding(int contentBottom, int barTop) {
        return Math.max(0, contentBottom - barTop);
    }

    /** The first visible list in a view tree: the settings list. */
    static View findList(View v) {
        if (v instanceof android.widget.AbsListView && v.isShown()) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = findList(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The action bar's view, by its class (framework or the phone maker's). */
    static View findBar(View v) {
        if (v.isShown() && v.getClass().getName().contains("ActionBarContainer")) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = findBar(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Where the status bar and action bar end, in window coordinates. */
    private static int barsBottom(Activity activity, int statusTop) {
        View bar = findBar(activity.getWindow().getDecorView());
        if (bar != null) {
            int[] loc = new int[2];
            bar.getLocationInWindow(loc);
            return Math.max(statusTop, loc[1] + bar.getHeight());
        }
        ActionBar ab = activity.getActionBar();
        return statusTop + (ab != null && ab.isShowing() ? ab.getHeight() : 0);
    }

    public static void apply(Activity activity) {
        final View content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        final int baseTop = content.getPaddingTop();
        final int baseBottom = content.getPaddingBottom();
        content.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        WindowInsets insets = content.getRootWindowInsets();
                        if (insets == null) return;
                        // The settings list, where stock Android insets it; else the content.
                        View list = findList(content);
                        View target = list != null && list.isShown() ? list : content;
                        int statusTop = insets.getInsets(WindowInsets.Type.statusBars()).top;
                        int navBottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                        int barsBottom = barsBottom(activity, statusTop);
                        int[] loc = new int[2];
                        target.getLocationInWindow(loc);
                        int rootHeight = content.getRootView().getHeight();
                        // Where the list would be without this padding.
                        int addedTop = content.getPaddingTop() - baseTop;
                        int addedBottom = content.getPaddingBottom() - baseBottom;
                        int targetTop = loc[1] + target.getPaddingTop() - addedTop;
                        int targetBottom = loc[1] + target.getHeight()
                                - target.getPaddingBottom() + addedBottom;
                        int top = baseTop + topPadding(targetTop, barsBottom);
                        int bottom = baseBottom + bottomPadding(targetBottom, rootHeight - navBottom);
                        if (top != content.getPaddingTop() || bottom != content.getPaddingBottom()) {
                            content.setPadding(content.getPaddingLeft(), top,
                                    content.getPaddingRight(), bottom);
                        }
                    }
                });
    }
}
