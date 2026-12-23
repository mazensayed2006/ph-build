package com.devicehealth.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The media record: three states, and a permission that is ready only when it was granted. */
public class NativeMediaTest {

    @Test
    public void aRecordingIsInExactlyOneState() {
        assertEquals(NativeMedia.RECORDING, NativeMedia.state("recording"));
        assertEquals(NativeMedia.STOPPED, NativeMedia.state(" STOPPED "));
        assertEquals(NativeMedia.NONE, NativeMedia.state(""));
        assertEquals(NativeMedia.NONE, NativeMedia.state(null));
        assertEquals(NativeMedia.NONE, NativeMedia.state("paused"));
    }

    @Test
    public void onlyAGrantedPermissionIsReady() {
        assertTrue(NativeMedia.ready(true));
        assertFalse("a refused permission is not ready, and is not remembered as one", NativeMedia.ready(false));
    }
}
