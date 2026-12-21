/*
 * OURS, not theirs. The donation flow and its payment client are not part of this app, but the
 * dependency graph still names this repository, so it stays as an empty seam rather than a stub of
 * a payment system we do not have.
 */

package org.signal.donations.permits

/** The permit issuer the removed donation client used. Nothing issues permits in this app. */
object NetworkDonationPermitIssuer

/** Kept so the dependency graph resolves; it holds nothing and issues nothing. */
class DonationPermitsRepository(issuer: NetworkDonationPermitIssuer, serverParams: Any?)
