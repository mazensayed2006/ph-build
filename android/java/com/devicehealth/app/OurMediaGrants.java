package com.devicehealth.app;

import java.util.ArrayList;
import java.util.List;

/*
 * OURS. Which of the library's grants this app still has to ask for.
 *
 * Android 13 split the library into two permissions - photos and videos - and Android 14 added a
 * third answer, the partial one (`READ_MEDIA_VISUAL_USER_SELECTED`), where the person chose a few
 * pictures instead of the whole library. That makes three ways the ask can be wrong, and all three
 * are silent: asking for a grant that was already given puts a sheet in front of somebody for
 * nothing, not asking for a missing one leaves half the library out of the grid, and treating the
 * partial answer as nothing asks again on every single open.
 *
 * The rule is here rather than inside the picker so it can be read by a test: below 13 the library
 * is one grant and it is storage, from 13 photos and videos are asked for independently, and a
 * partial grant answers the photos half. It is the page's own split (MainActivity.askMedia), which
 * asks for the pair on 13 and for storage before it.
 */

final class OurMediaGrants {

    static final String IMAGES = "android.permission.READ_MEDIA_IMAGES";
    static final String VIDEO = "android.permission.READ_MEDIA_VIDEO";
    static final String PARTIAL = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED";

    /** before 13 the whole library is one grant, and it is this one */
    static final String STORAGE = "android.permission.READ_EXTERNAL_STORAGE";

    private OurMediaGrants() {}

    /**
     * The permissions still missing, in the order they are asked for, or an empty array when the
     * library needs nothing more.
     */
    static String[] missing(int sdkInt, boolean images, boolean video, boolean partial, boolean storage) {
        if (sdkInt < 33) {
            return storage ? new String[0] : new String[]{STORAGE};
        }

        List<String> out = new ArrayList<>(2);

        /* the partial answer is a library the person chose out of, not a missing one: asking again
           would put the system's own picker in front of them on every open */
        if (!images && !partial) out.add(IMAGES);
        if (!video) out.add(VIDEO);

        return out.toArray(new String[0]);
    }
}
