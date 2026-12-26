package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.text.InputType;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class PasteOfferTest {
    private static final int LINK = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    private static final int EMAIL = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
    private static final int WEB_EMAIL = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS;
    private static final int NUMBER = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
    private static final int PHONE = InputType.TYPE_CLASS_PHONE;

    private static String find(final int field, final String... texts) {
        return PasteOffer.find(field, Arrays.asList(texts));
    }

    @Test
    public void eachFieldGetsItsKind() {
        final String[] copied = {"See you at 8", "sam@example.com", "482913", "https://example.com/a?b=c", "+1 (555) 010-9999"};
        assertEquals("https://example.com/a?b=c", find(LINK, copied));
        assertEquals("sam@example.com", find(EMAIL, copied));
        assertEquals("sam@example.com", find(WEB_EMAIL, copied));
        assertEquals("482913", find(NUMBER, copied));
        assertEquals("482913", find(PHONE, copied));
        assertEquals("+1 (555) 010-9999", find(PHONE, copied[0], copied[1], copied[3], copied[4]));
    }

    @Test
    public void theNewestThatFitsWins() {
        assertEquals("222222", find(NUMBER, "words", "222222", "111111"));
    }

    @Test
    public void links() {
        for (final String link : new String[] {"example.com", "www.example.co.uk/path", "HTTP://EXAMPLE.COM", "example.com:8080/x"}) {
            assertEquals(link, find(LINK, " " + link + "\n"));
        }
        for (final String other : new String[] {"example", "sam@example.com", "3.14", "see example.com", "https://a.b c", "javascript:alert(1)"}) {
            assertNull(other, find(LINK, other));
        }
    }

    @Test
    public void numbersAndCodes() {
        assertEquals("123456", find(NUMBER, "123 456"));
        assertEquals("123456", find(NUMBER, "123-456"));
        assertEquals("-12.50", find(NUMBER, "-12.50"));
        for (final String other : new String[] {"2026-12-22", "code 123456", "4111 1111 1111 1111", "4111111111111111", "12:30", "+15550109999", ""}) {
            assertNull(other, find(NUMBER, other));
        }
        assertNull("too short for a phone", find(PHONE, "911"));
        assertNull("a card number", find(PHONE, "4111 1111 1111 1111"));
    }

    @Test
    public void otherFieldsGetNothing() {
        final String[] copied = {"https://example.com", "sam@example.com", "482913"};
        for (final int field : new int[] {
                InputType.TYPE_CLASS_TEXT,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_DATETIME, InputType.TYPE_NULL}) {
            assertNull(find(field, copied));
        }
        assertNull(PasteOffer.find(LINK, Collections.emptyList()));
    }
}
