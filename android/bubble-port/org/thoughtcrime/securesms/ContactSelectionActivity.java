package org.thoughtcrime.securesms;

/**
 * OURS. A stand-in for their ContactSelectionActivity, which was not carried over.
 *
 * Their version is the shared base of the screens that pick people from the address book. The
 * first version of our app has no address book to pick from, so the base does nothing and the
 * screen that extends it keeps its own behaviour.
 */
public abstract class ContactSelectionActivity extends BaseActivity {
}
