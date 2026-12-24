package com.devicehealth.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * The library's two grants, proved here.
 *
 * The picker used to ask for the video half only, so a phone that allowed photos and not videos
 * showed a library of pictures and no videos - and one that allowed videos and not photos showed the
 * reverse - with nothing on screen to say a permission was missing. These tests hold the three ways
 * the ask can be wrong: asking for what was already given, not asking for what is missing, and
 * treating the partial answer on Android 14 as if nothing had been granted.
 */
public class OurMediaGrantsTest {

    private static final int API_33 = 33;
    private static final int API_34 = 34;

    @Test
    public void beforeThirteenTheLibraryIsOneGrant() {
        assertEquals(0, OurMediaGrants.missing(32, false, false, false, true).length);

        assertArrayEquals(new String[]{OurMediaGrants.STORAGE},
                OurMediaGrants.missing(32, false, false, false, false));
        assertArrayEquals(new String[]{OurMediaGrants.STORAGE},
                OurMediaGrants.missing(26, false, false, false, false));
    }

    @Test
    public void bothGrantedAsksForNothing() {
        assertEquals(0, OurMediaGrants.missing(API_33, true, true, false, false).length);
    }

    @Test
    public void theMissingHalfIsTheOneAskedFor() {
        assertArrayEquals(new String[]{OurMediaGrants.VIDEO},
                OurMediaGrants.missing(API_33, true, false, false, false));

        assertArrayEquals(new String[]{OurMediaGrants.IMAGES},
                OurMediaGrants.missing(API_33, false, true, false, false));
    }

    @Test
    public void bothMissingAreAskedForTogether() {
        assertArrayEquals(new String[]{OurMediaGrants.IMAGES, OurMediaGrants.VIDEO},
                OurMediaGrants.missing(API_33, false, false, false, false));
    }

    @Test
    public void aPartialGrantAnswersThePhotos() {
        assertArrayEquals("nothing is missing once the person chose their pictures and allowed video",
                new String[0],
                OurMediaGrants.missing(API_34, false, true, true, false));

        assertArrayEquals("the video half is still owed",
                new String[]{OurMediaGrants.VIDEO},
                OurMediaGrants.missing(API_34, false, false, true, false));
    }
}
