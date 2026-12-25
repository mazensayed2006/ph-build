package com.devicehealth.app.harness;

import android.app.Application;
import android.content.Context;

import com.devicehealth.app.IdentityKey;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Stage 0: a sign-out takes the session, not the phone's identity.
 *
 * The bug this exists for is the one the whole rebuild rests on. The identity blob - this phone's key
 * pair, and the 24 words inside it - lived in `SharedPreferences("ph")`, and `NativeSignOut.wipeLocal`
 * cleared that whole file. So signing out took the key with it, the next key use made a different
 * one, and every message and file sealed before the sign-out stopped opening for good. The blob has
 * its own file in `noBackupFilesDir` now, and the wipe calls `IdentityKey.keep` before it clears
 * anything.
 *
 * Two things are checked here, and only two, because they are the two a JVM can see:
 *
 *   1. the identity file is still there, byte for byte, after a sign-out, and the session's own
 *      preferences are not;
 *   2. a phone with no identity keeps having none: the wipe never invents a key.
 *
 * WHAT IS NOT HERE, ON PURPOSE: "a message sealed before the sign-out still opens after it". The
 * body cipher is derived from this phone's key AND the peer's, and the peer's key is legitimately
 * part of the session the sign-out clears. Proving that assertion needs the peer, which means two
 * devices: it is the delivery gate's check (sign out, sign in, open the old message), and this suite
 * would only be guessing at it. The identity half is what stage 0 changed, and it is what this holds.
 */
@RunWith(RobolectricTestRunner.class)
public class IdentitySurvivesSignOutTest {

    /** Ek's home: the file the wrapped identity blob lives in, outside every preferences file. */
    private static final String BLOB = "ph_ek.blob";

    @Test
    public void theIdentityBlobOutlivesASignOut() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        File blob = new File(app.getNoBackupFilesDir(), BLOB);
        File dir = blob.getParentFile();
        if (dir != null && !dir.isDirectory()) {
            assertTrue("cannot create " + dir, dir.mkdirs());
        }
        byte[] wrapped = "wrapped-identity-blob".getBytes(StandardCharsets.UTF_8);
        Files.write(blob.toPath(), wrapped);

        assertTrue(app.getSharedPreferences("ph", Context.MODE_PRIVATE)
                .edit().putString("session", "a-token").commit());
        assertTrue(app.getSharedPreferences("ph_web", Context.MODE_PRIVATE)
                .edit().putString("page", "a-key").commit());

        signOut(app);

        assertTrue("the identity blob is still on the phone after a sign-out", blob.isFile());
        assertEquals("and it is untouched",
                new String(wrapped, StandardCharsets.UTF_8),
                new String(Files.readAllBytes(blob.toPath()), StandardCharsets.UTF_8));
        assertFalse("the session is gone",
                app.getSharedPreferences("ph", Context.MODE_PRIVATE).contains("session"));
        assertFalse("and the page's own copy too",
                app.getSharedPreferences("ph_web", Context.MODE_PRIVATE).contains("page"));
    }

    @Test
    public void aSignOutNeverMakesAKey() {
        Application app = RuntimeEnvironment.getApplication();
        File blob = new File(app.getNoBackupFilesDir(), BLOB);

        assertFalse("a phone with no identity says so, it does not make one", IdentityKey.keep(app));
        assertFalse("and no blob was invented for it", blob.exists());
    }

    /**
     * `NativeSignOut.wipeLocal` is package-private: it is not an entry point, it is the half of
     * `signOut` that runs after the network. Called here by reflection so the test exercises the wipe
     * itself rather than the sign-out flow around it.
     */
    private static void signOut(Context context) throws Exception {
        Method wipe = Class.forName("com.devicehealth.app.NativeSignOut")
                .getDeclaredMethod("wipeLocal", Context.class);
        wipe.setAccessible(true);
        wipe.invoke(null, context);
    }
}
