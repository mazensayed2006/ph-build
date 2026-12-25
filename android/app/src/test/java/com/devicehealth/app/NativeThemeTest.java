package com.devicehealth.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The theme record, proved here: the default is the system (so a fresh install looks exactly as it
 * did before this file existed), a chosen value wins over the system, and a value this build does
 * not know is not a theme.
 */
public class NativeThemeTest {

    @Test
    public void nothingChosenMeansTheSystemDecides() {
        assertEquals("", NativeTheme.stored(""));
        assertEquals("", NativeTheme.stored(null));
        assertTrue("a dark system draws dark", NativeTheme.dark("", true));
        assertFalse("a light system draws light", NativeTheme.dark("", false));
    }

    @Test
    public void aChosenThemeWinsOverTheSystem() {
        assertTrue("dark chosen on a light system", NativeTheme.dark("dark", false));
        assertFalse("light chosen on a dark system", NativeTheme.dark("light", true));
    }

    @Test
    public void theStoredValueIsNormalised() {
        assertEquals("dark", NativeTheme.stored(" DARK "));
        assertEquals("light", NativeTheme.stored("Light"));
        assertEquals("dark", NativeTheme.stored("dark"));
    }

    @Test
    public void aValueThisBuildDoesNotKnowIsNotATheme() {
        assertEquals("", NativeTheme.stored("sepia"));
        assertEquals("", NativeTheme.stored("1"));
        assertTrue("so the system still decides", NativeTheme.dark("sepia", true));
        assertFalse(NativeTheme.dark("sepia", false));
    }
}
