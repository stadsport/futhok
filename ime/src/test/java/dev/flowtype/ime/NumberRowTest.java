package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.text.InputType;

import org.junit.Test;

public class NumberRowTest {
    @Test
    public void theOtherRowsKeepTheirHeight() {
        for (int plain = 300; plain < 2000; plain++) {
            final int with = NumberRow.withRow(plain);
            assertEquals(plain, with - NumberRow.partOf(with), 1);
            assertEquals(plain * 0.2, NumberRow.partOf(with), 1);
        }
    }

    @Test
    public void passwordsTypedWithLettersAlwaysHaveIt() {
        final int text = InputType.TYPE_CLASS_TEXT;
        for (final int type : new int[] {InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD}) {
            assertTrue(NumberRow.isPassword(text | type));
        }
        assertFalse(NumberRow.isPassword(text));
        assertFalse(NumberRow.isPassword(text | InputType.TYPE_TEXT_VARIATION_URI));
        assertFalse(NumberRow.isPassword(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD));
        assertFalse(NumberRow.isPassword(0));
    }

    @Test
    public void eachScreenHasItsOwnSwitch() {
        assertNotEquals(NumberRow.prefKey(411), NumberRow.prefKey(750));
        assertEquals("a Fold's main screen, whatever its display size", NumberRow.prefKey(600), NumberRow.prefKey(900));
    }
}
