package dev.flowtype.ime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which of the extra keys (KeyWidths.EXTRAS) there are now. The layout button and the Globe key
 * always; the clipboard, translator and mic only while those features are on. The keyboard says
 * so before it builds its keys, which hold the extra keys the user put among them.
 */
public final class BarKeys {
    private BarKeys() {}

    private static volatile List<String> sOffered = of(false, false, false);

    static List<String> of(boolean clipboard, boolean translator, boolean mic) {
        List<String> out = new ArrayList<>();
        out.add(KeyWidths.EXTRA_LAYOUT);
        if (clipboard) out.add(KeyWidths.EXTRA_CLIPBOARD);
        if (translator) out.add(KeyWidths.EXTRA_TRANSLATOR);
        if (mic) out.add(KeyWidths.EXTRA_MIC);
        out.add(KeyWidths.EXTRA_GLOBE);
        return Collections.unmodifiableList(out);
    }

    public static List<String> offered() {
        return sOffered;
    }

    /** Returns whether this is a change, after which keyboards built before are out of date. */
    public static boolean setOffered(boolean clipboard, boolean translator, boolean mic) {
        List<String> now = of(clipboard, translator, mic);
        if (now.equals(sOffered)) return false;
        sOffered = now;
        return true;
    }
}
