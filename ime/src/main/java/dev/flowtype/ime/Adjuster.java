package dev.flowtype.ime;

/**
 * The keyboard's rectangle changed in steps, for screen readers, which can't drag its edges. Plain
 * numbers: {left, top, right, bottom}.
 */
final class Adjuster {
    static final int HEIGHT = 0, WIDTH = 1, ACROSS = 2, UP = 3;
    /** Steps from one end to the other. */
    static final int STEPS = 20;

    /** The room there is, and the smallest and largest keyboard. */
    static final class Limits {
        final float width, bottom, minWidth, minHeight, maxHeight;

        Limits(final float width, final float bottom, final float minWidth, final float minHeight,
                final float maxHeight) {
            this.width = width;
            this.bottom = bottom;
            this.minWidth = minWidth;
            this.minHeight = minHeight;
            this.maxHeight = Math.min(maxHeight, bottom);
        }
    }

    private Adjuster() {}

    private static float clamp(final float v, final float min, final float max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Where [what] is between its ends, from 0 to 100. */
    static int percent(final int what, final float[] r, final Limits l) {
        final float width = r[2] - r[0], height = r[3] - r[1];
        final float at, room;
        switch (what) {
            case HEIGHT:
                at = height - l.minHeight;
                room = l.maxHeight - l.minHeight;
                break;
            case WIDTH:
                at = width - l.minWidth;
                room = l.width - l.minWidth;
                break;
            case ACROSS:
                at = r[0];
                room = l.width - width;
                break;
            default:
                at = l.bottom - r[3];
                room = l.bottom - height;
        }
        return room < 1 ? 0 : Math.round(100 * clamp(at / room, 0, 1));
    }

    /** [r] with [what] at [percent] of the way. The keyboard grows about its middle and from its bottom. */
    static float[] at(final int what, final float percent, final float[] r, final Limits l) {
        final float part = clamp(percent, 0, 100) / 100;
        final float[] out = r.clone();
        final float width = r[2] - r[0], height = r[3] - r[1];
        switch (what) {
            case HEIGHT:
                out[1] = r[3] - (l.minHeight + part * (l.maxHeight - l.minHeight));
                if (out[1] < 0) { // no room above: down, as far as there is any
                    out[3] = Math.min(l.bottom, out[3] - out[1]);
                    out[1] = 0;
                }
                break;
            case WIDTH:
                final float wide = l.minWidth + part * (l.width - l.minWidth);
                out[0] = clamp((r[0] + r[2] - wide) / 2, 0, l.width - wide);
                out[2] = out[0] + wide;
                break;
            case ACROSS:
                out[0] = part * Math.max(0, l.width - width);
                out[2] = out[0] + width;
                break;
            default:
                out[3] = l.bottom - part * Math.max(0, l.bottom - height);
                out[1] = out[3] - height;
        }
        return out;
    }

    /** One step further ([by] 1) or back (-1). */
    static float[] step(final int what, final int by, final float[] r, final Limits l) {
        return at(what, percent(what, r, l) + by * 100f / STEPS, r, l);
    }
}
