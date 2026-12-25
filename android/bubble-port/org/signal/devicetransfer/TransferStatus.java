package org.signal.devicetransfer;

/**
 * OURS. A stand-in for their TransferStatus, which was not carried over.
 *
 * Their app posts one of these on the bus while a phone-to-phone transfer runs, and the passphrase
 * gate reads it to keep the app on the transfer screen. This build has no transfer, so nothing ever
 * posts one and the gate never sees it.
 */
public class TransferStatus {
}
