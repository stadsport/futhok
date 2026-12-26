package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.inputmethod.keyboard.KeyboardId;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

public class NumberPadTest {
    private static final File MAIN = new File("src/flowlayout/res/xml-sw600dp");

    private static String read(final File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), "UTF-8");
    }

    @Test
    public void thePadIsAsWideAsAHalfAndTheOtherKeyLeavesAGap() {
        for (int width = 1200; width < 2600; width += 7) {
            final int pad = width - NumberPad.emptyWidth(width);
            assertEquals(width * SplitTilt.HALF_WIDTH, pad, 1);
            // Enough of a gap for the tilt to see two halves (SplitTilt.halfWidth).
            assertTrue(NumberPad.emptyWidth(width) - NumberPad.sideKeyWidth(width) > width * 0.4);
        }
    }

    @Test
    public void onlyNumberAndPhonePads() {
        assertTrue(NumberPad.isPad(KeyboardId.ELEMENT_NUMBER));
        assertTrue(NumberPad.isPad(KeyboardId.ELEMENT_PHONE));
        assertTrue(NumberPad.isPad(KeyboardId.ELEMENT_PHONE_SYMBOLS));
        assertFalse(NumberPad.isPad(KeyboardId.ELEMENT_ALPHABET));
        assertFalse(NumberPad.isPad(KeyboardId.ELEMENT_SYMBOLS));
    }

    /** The main screen's pads are the cover screen's, with every digit and no rarely used symbols. */
    @Test
    public void theMainScreenHasThePhonesPads() throws Exception {
        final String numbers = read(new File(MAIN, "rows_number_normal.xml"));
        for (char digit = '0'; digit <= '9'; digit++) {
            assertTrue(numbers.contains("latin:keySpec=\"" + digit + "\""));
        }
        for (final String gone : new String[] {"(", ")", "=", "*", "#"}) {
            assertFalse(gone, numbers.contains("latin:keySpec=\"" + gone + "\"")
                    || numbers.contains("latin:keySpec=\"\\" + gone + "\""));
        }
        assertTrue(read(new File(MAIN, "kbd_phone_symbols.xml")).contains("@xml/rows_phone_symbols"));
        for (final String name : new String[] {"kbd_number", "kbd_phone", "kbd_phone_symbols"}) {
            assertEquals(read(new File(MAIN, name + ".xml")),
                    read(new File(MAIN.getPath() + "-land", name + ".xml")));
        }
    }
}
