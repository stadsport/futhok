package dev.flowtype.ime;

import android.view.Display;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The display's refresh rate. */
public final class Refresh {
    private Refresh() {}

    /** The fastest rate of the display at the resolution it is in; 0 if it has only one. */
    public static float fastest(final Display display) {
        final Display.Mode now = display.getMode();
        final List<Float> rates = new ArrayList<>();
        for (final Display.Mode mode : display.getSupportedModes()) {
            if (mode.getPhysicalWidth() != now.getPhysicalWidth()
                    || mode.getPhysicalHeight() != now.getPhysicalHeight()) {
                continue;
            }
            rates.add(mode.getRefreshRate());
        }
        return fastest(rates);
    }

    static float fastest(final List<Float> rates) {
        if (rates.isEmpty()) return 0;
        final float fastest = Collections.max(rates);
        return fastest > Collections.min(rates) + 1 ? fastest : 0;
    }
}
