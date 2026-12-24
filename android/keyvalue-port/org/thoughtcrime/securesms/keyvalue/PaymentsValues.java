package org.thoughtcrime.securesms.keyvalue;

/**
 * OURS. A stand-in for the payments values, which this tree does not carry.
 *
 * Payments are not in this build at all: the conversation asks whether mobile coin is on before it
 * draws a payment row, and the answer is no.
 */
public class PaymentsValues {

  public boolean mobileCoinPaymentsEnabled() { return false; }

  public boolean paymentsEnabled() { return false; }
}
