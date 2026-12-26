package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SystemBarsPaddingTest {
    @Test
    public void padsOnlyWhatTheBarsCover() {
        // One UI: the list starts at the top of the window, under 110 px of status bar and
        // 170 px of header.
        assertEquals(280, SystemBarsPadding.topPadding(0, 110 + 170));
        // Stock Android: the list already starts below the header.
        assertEquals(0, SystemBarsPadding.topPadding(280, 280));
        assertEquals(0, SystemBarsPadding.topPadding(300, 280));
    }

    @Test
    public void padsTheBottomOnlyUnderTheNavigationBar() {
        assertEquals(48, SystemBarsPadding.bottomPadding(2520, 2520 - 48));
        assertEquals(0, SystemBarsPadding.bottomPadding(2400, 2472));
    }
}
