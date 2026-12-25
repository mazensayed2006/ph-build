package org.thoughtcrime.securesms;

/**
 * OURS. A stand-in for their PassphraseActivity, which was not carried over.
 *
 * Their version is the shared base of the passphrase screens: it holds the master-secret listener
 * and hands the unlocked app on to the next screen. Our app has no passphrase, so the base does
 * nothing and the two screens that extend it keep their own behaviour.
 */
public abstract class PassphraseActivity extends BaseActivity {

  /** Theirs: hands the unlocked secret to the screen once the passphrase is right. */
  protected void setMasterSecret(org.thoughtcrime.securesms.crypto.MasterSecret masterSecret) {}

  /** Theirs: what a screen clears on the way out. */
  protected void cleanup() {}
}
