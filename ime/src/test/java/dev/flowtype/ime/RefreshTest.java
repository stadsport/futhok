package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class RefreshTest {
    @Test
    public void asksForTheFastestRateWhereThereIsAChoice() {
        assertEquals(120.00001f, Refresh.fastest(Arrays.asList(60.000004f, 120.00001f, 10f)), 0);
        assertEquals("one rate only", 0, Refresh.fastest(Arrays.asList(60f, 60.000004f)), 0);
        assertEquals(0, Refresh.fastest(Collections.emptyList()), 0);
    }
}
