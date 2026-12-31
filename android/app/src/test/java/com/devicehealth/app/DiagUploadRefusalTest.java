package com.devicehealth.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;

/**
 * A HARNESS MUST NOT WRITE INTO THE FEED THE MEASUREMENT IS READ FROM.
 *
 * On 31/12 two CI runs posted rows into the live diag feed from an emulator: 11:16:06 and 11:24:07,
 * device sdk_gphone64_x86_64, app 1.4.20, "session 1.4.20 started". The APK under test is the release
 * build, so `BuildConfig.DEBUG` says nothing, and the run is driven by adb, so no Instrumentation is
 * attached either - the `testBase` seam that already stopped the Robolectric suite from doing the same
 * thing on 29/12 never applied to it. What is left is the emulator itself, and that is what these
 * tests hold: the address the diag transport is given, decided by the app and not by the caller.
 *
 * The addresses here are deliberately not the shipping one and not resolvable (`harness.invalid`), so
 * a test that would one day pass by actually posting cannot: it fails on the missing trace line first.
 */
@RunWith(RobolectricTestRunner.class)
public class DiagUploadRefusalTest {

    /** The exact strings today's rows came from, and a phone's, side by side. */
    @Test
    public void theEmulatorThatWroteIntoTheFeedIsAHarness() {
        assertTrue(Endpoints.looksLikeEmulator("ranchu",
                "google/sdk_gphone64_x86_64/emu64x:14/UQ1A.240205.004/11269751:userdebug/dev-keys",
                "sdk_gphone64_x86_64"));
        assertTrue(Endpoints.looksLikeEmulator("goldfish",
                "generic/sdk/generic:13/TQ3A.230805.001/10316531:userdebug/test-keys", "sdk_gphone_x86"));
    }

    @Test
    public void aPhoneIsNotAHarness() {
        assertFalse(Endpoints.looksLikeEmulator("oriole",
                "google/oriole/oriole:14/UQ1A.240105.004/10817388:user/release-keys", "Pixel 6"));
        assertFalse(Endpoints.looksLikeEmulator("qcom",
                "samsung/r0qxxx/r0q:13/TP1A.220624.014/S911BXXU1AWA3:user/release-keys", "SM-S911B"));
        assertFalse(Endpoints.looksLikeEmulator(null, null, null));
    }

    /** The JVM suite is a harness by the classpath alone, with no seam set. */
    @Test
    public void theJvmSuiteIsAHarnessWithoutBeingTold() {
        Endpoints.harnessForTests(null);
        assertTrue(Endpoints.isHarness());
    }

    /** A harness is given no diag address at all when the only address is a real one. */
    @Test
    public void aHarnessIsNotGivenARealFeed() {
        Endpoints.harnessForTests(Boolean.TRUE);
        Endpoints.testBase = "http://harness.invalid:9";
        assertEquals("http://harness.invalid:9", Endpoints.base());
        assertNull(Endpoints.diagBase());
    }

    /** A harness address stays a harness address: the proofs still read their own reader. */
    @Test
    public void aHarnessKeepsItsOwnAddress() {
        Endpoints.harnessForTests(Boolean.TRUE);
        Endpoints.testBase = "http://127.0.0.1:9";
        assertEquals("http://127.0.0.1:9", Endpoints.diagBase());
    }

    /** A phone keeps the address it always had: nothing about production changed. */
    @Test
    public void aPhoneKeepsItsAddress() {
        Endpoints.harnessForTests(Boolean.FALSE);
        Endpoints.testBase = "http://harness.invalid:9";
        assertEquals("http://harness.invalid:9", Endpoints.diagBase());
        Endpoints.testBase = null;
        assertEquals(Endpoints.BASE, Endpoints.diagBase());
    }

    /** The uploader refuses, and says so, so a run can prove the refusal happened on the device. */
    @Test
    public void theUploaderRefusesAndLeavesTheLine() {
        Trace.install(RuntimeEnvironment.getApplication());
        Endpoints.harnessForTests(Boolean.TRUE);
        Endpoints.testBase = "http://harness.invalid:9";
        assertFalse(ErrorUpload.post(RuntimeEnvironment.getApplication(), "{}"));
        String[] lines = Trace.recent(80);
        boolean said = false;
        for (String line : lines) {
            if (line != null && line.contains("diag.upload.refused")) said = true;
        }
        assertTrue("the uploader did not record the refusal: " + Arrays.toString(lines), said);
    }

    @After
    public void resetTheSeam() {
        Endpoints.harnessForTests(null);
        Endpoints.testBase = "http://127.0.0.1:9";
    }
}
