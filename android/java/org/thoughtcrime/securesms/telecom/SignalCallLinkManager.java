package org.thoughtcrime.securesms.telecom;

import org.thoughtcrime.securesms.service.webrtc.links.CallLinkCredentials;
import org.thoughtcrime.securesms.service.webrtc.links.ReadCallLinkResult;

import io.reactivex.rxjava3.core.Single;

/**
 * OURS. A stand-in for the call link manager, which this tree does not carry.
 *
 * Calls are not in this build. The one caller is the link preview: a call link pasted into a
 * conversation asks what it points at, and gets the same answer the real manager gives for a link
 * it cannot read, so the preview falls back to the plain link instead of waiting forever.
 */
public class SignalCallLinkManager {

  public Single<ReadCallLinkResult> readCallLink(CallLinkCredentials credentials) {
    return Single.just(new ReadCallLinkResult.Failure((short) 0));
  }
}
