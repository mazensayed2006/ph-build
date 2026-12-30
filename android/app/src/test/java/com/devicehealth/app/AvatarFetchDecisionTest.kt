package com.devicehealth.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The one decision that decides whether a device that has never seen the picture asks for it.
 *
 * This is the user-visible case in his words: a phone signs in and shows a letter where a photo
 * should be, because nothing ever fetched it. `AvatarSync.needsFetch` is what has to answer "ask"
 * for that phone and "do not ask" for one that already draws the account's current picture.
 *
 * The four states are the whole rule, and three of them are the ways a phone can look like it has
 * the picture when it does not: no bytes, bytes with no pointer, and bytes from an older key.
 */
@RunWith(RobolectricTestRunner::class)
class AvatarFetchDecisionTest {

    /** A device that has never had the picture: the state a freshly signed-in phone is in. */
    @Test
    fun `a phone with nothing fetches what the account names`() {
        assertTrue(AvatarSync.needsFetch("m/one", "", 0, false))
    }

    /** Bytes on disk with no pointer draw nothing, so the phone still has to ask. */
    @Test
    fun `bytes with no pointer are not a picture`() {
        assertTrue(AvatarSync.needsFetch("m/one", "m/one", 4096, false))
    }

    /** The pointer is set but the file is gone - a cleared cache is enough to need it again. */
    @Test
    fun `a pointer with no bytes is not a picture`() {
        assertTrue(AvatarSync.needsFetch("m/one", "m/one", 0, true))
    }

    /** A picture changed on the other phone is a fetch even though this one already draws one. */
    @Test
    fun `a different key on the account always fetches`() {
        assertTrue(AvatarSync.needsFetch("m/two", "m/one", 4096, true))
    }

    /** The one state that must not fetch: this phone already draws the account's current picture. */
    @Test
    fun `the same picture already drawn is left alone`() {
        assertFalse(AvatarSync.needsFetch("m/one", "m/one", 4096, true))
    }

    /** No picture on the account: nothing to fetch, and nothing cleared by this path. */
    @Test
    fun `an account with no picture asks for nothing`() {
        assertFalse(AvatarSync.needsFetch("", "m/one", 4096, true))
    }
}
