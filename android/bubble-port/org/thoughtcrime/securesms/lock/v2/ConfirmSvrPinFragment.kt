/*
 * OURS. A stand-in for ConfirmSvrPinFragment, which this tree does not carry.
 *
 * The registration-lock PIN screens are a graph of three fragments and this app has the two
 * activities and the graph but not the screens. The destination has to exist or the graph does not
 * build, so it exists and draws nothing; the PIN this app asks for is its own lock screen, not this
 * one. Listed in KNOWN-GAPS.md.
 */
package org.thoughtcrime.securesms.lock.v2

import androidx.fragment.app.Fragment

class ConfirmSvrPinFragment : Fragment()
