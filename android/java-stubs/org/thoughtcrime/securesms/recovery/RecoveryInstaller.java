package org.thoughtcrime.securesms.recovery;

import android.content.Context;

/**
 * A signature-only stand-in for the Kotlin `object RecoveryInstaller`, so `check-java-compile.sh`
 * can typecheck the Java files that call it.
 *
 * The real class is Kotlin in `glue/`, and Gradle compiles Kotlin before Java, so the app build sees
 * the real thing. This folder is outside every source set and is never compiled into the app; it
 * exists because javac, run on its own, has no idea a Kotlin object exists - and a Java file that
 * names one would fail here for a reason that is not a real defect.
 *
 * Return types are Object on purpose: the callers use these as statements, and naming the Kotlin
 * return types would mean stubbing RecoveryEnvelope and RecoveryMaterial too.
 */
public class RecoveryInstaller {

    public static final RecoveryInstaller INSTANCE = new RecoveryInstaller();

    public Object enrollPaper(Context context, String paperCode) {
        return null;
    }

    public Object restoreWithPaperCodeFromSession(Context context, String paperCode) {
        return null;
    }
}
