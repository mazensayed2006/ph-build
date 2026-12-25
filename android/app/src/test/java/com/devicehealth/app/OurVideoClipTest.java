package com.devicehealth.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.signal.core.models.media.TransformProperties;

/**
 * What a clip carries to the upload, proved here.
 *
 * The trim screen answers in milliseconds and their compressor reads microseconds, and the two ways
 * that translation can go wrong are both silent: a range that is not a range cuts the clip to
 * nothing, and a range that covers the whole clip sends it through a re-encode nobody asked for.
 * These tests hold those, and the one case that must never reach the compressor at all - an answer
 * with nothing chosen in it.
 */
public class OurVideoClipTest {

    private static final long FIVE_SECONDS = 5000L;

    @Test
    public void nothingChosenCarriesNothing() {
        assertNull(OurVideoClip.plan(FIVE_SECONDS, 0L, FIVE_SECONDS, false, false));
        assertNull("the screen opened and closed on the whole clip",
                OurVideoClip.plan(FIVE_SECONDS, 0L, 0L, false, false));
    }

    @Test
    public void aRangeIsATrimInMicroseconds() {
        OurVideoClip.Plan plan = OurVideoClip.plan(FIVE_SECONDS, 1000L, 3000L, false, false);

        assertNotNull(plan);
        assertTrue(plan.trim);
        assertEquals(1_000_000L, plan.startUs);
        assertEquals(3_000_000L, plan.endUs);
        assertEquals(OurVideoClip.STANDARD, plan.quality);
        assertFalse(plan.muted);
    }

    @Test
    public void aRangeTheFileDoesNotHaveIsTheWholeClip() {
        OurVideoClip.Plan past = OurVideoClip.plan(FIVE_SECONDS, 0L, 99_000L, false, false);
        assertNull("an end past the clip is the whole clip, so there is nothing to cut", past);

        OurVideoClip.Plan backwards = OurVideoClip.plan(FIVE_SECONDS, 4000L, 1000L, false, false);
        assertNull("an end before the start is not a range", backwards);

        OurVideoClip.Plan tooShort = OurVideoClip.plan(FIVE_SECONDS, 1000L, 1200L, false, false);
        assertNull("their own trim bar will not make a range under 500ms", tooShort);

        OurVideoClip.Plan startPastTheEnd = OurVideoClip.plan(FIVE_SECONDS, 9000L, 9500L, false, false);
        assertNull("a start past the clip is the whole clip", startPastTheEnd);
    }

    @Test
    public void aLengthThatCouldNotBeReadCutsNothing() {
        assertNull(OurVideoClip.plan(0L, 1000L, 2000L, false, false));
    }

    @Test
    public void aMuteWithoutATrimIsStillCarried() {
        OurVideoClip.Plan plan = OurVideoClip.plan(FIVE_SECONDS, 0L, FIVE_SECONDS, true, false);

        assertNotNull(plan);
        assertFalse("the whole clip is not a trim", plan.trim);
        assertTrue(plan.muted);
    }

    @Test
    public void theQualityTheScreenWasLeftOnIsCarried() {
        OurVideoClip.Plan high = OurVideoClip.plan(FIVE_SECONDS, 0L, FIVE_SECONDS, false, true);

        assertNotNull(high);
        assertEquals(OurVideoClip.HIGH, high.quality);
        assertFalse(high.trim);

        OurVideoClip.Plan standard = OurVideoClip.plan(FIVE_SECONDS, 1000L, 2000L, false, false);
        assertNotNull(standard);
        assertEquals(OurVideoClip.STANDARD, standard.quality);
    }

    @Test
    public void thePropertiesAreTheOnesTheirCompressorReads() {
        OurVideoClip.Plan plan = OurVideoClip.plan(FIVE_SECONDS, 1000L, 3000L, true, true);
        assertNotNull(plan);

        TransformProperties properties = OurVideoClip.properties(plan);

        assertTrue("a trim is a trim", properties.videoTrim);
        assertEquals(1_000_000L, properties.videoTrimStartTimeUs);
        assertEquals(3_000_000L, properties.videoTrimEndTimeUs);
        assertTrue("a muted clip goes out with no audio track", properties.videoMuted);
        assertEquals(OurVideoClip.HIGH, properties.sentMediaQuality);
        assertTrue("their compressor treats a trimmed or muted clip as edited", properties.getVideoEdited());
        assertFalse("the clip is ours to cut, not one to leave alone", properties.shouldSkipTransform());
    }

    @Test
    public void aMuteAloneIsAnEditButNotATrim() {
        OurVideoClip.Plan plan = OurVideoClip.plan(FIVE_SECONDS, 0L, FIVE_SECONDS, true, false);
        assertNotNull(plan);

        TransformProperties properties = OurVideoClip.properties(plan);

        assertFalse(properties.videoTrim);
        assertTrue(properties.videoMuted);
        assertTrue("muted is edited too: their compressor has to run", properties.getVideoEdited());
    }
}
