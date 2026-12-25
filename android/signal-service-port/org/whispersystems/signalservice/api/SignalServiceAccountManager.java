/**
 * Copyright (C) 2014-2016 Open Whisper Systems
 *
 * Licensed according to the LICENSE file in this repository.
 */

package org.whispersystems.signalservice.api;

import org.signal.libsignal.net.Network;
import org.whispersystems.signalservice.api.account.AccountApi;
import org.whispersystems.signalservice.api.groupsv2.ClientZkOperations;
import org.whispersystems.signalservice.api.groupsv2.GroupAvatarUploader;
import org.whispersystems.signalservice.api.groupsv2.GroupsV2Api;
import org.whispersystems.signalservice.api.groupsv2.GroupsV2Operations;
import org.signal.core.models.ServiceId.ACI;
import org.signal.core.models.ServiceId.PNI;
import org.whispersystems.signalservice.api.registration.RegistrationApi;
import org.whispersystems.signalservice.api.svr.SecureValueRecoveryV2;
import org.whispersystems.signalservice.api.svr.SecureValueRecoveryV3;
import org.whispersystems.signalservice.api.websocket.SignalWebSocket;
import org.signal.network.config.SignalServiceConfiguration;
import org.whispersystems.signalservice.internal.push.PushServiceSocket;
import org.whispersystems.signalservice.internal.push.WhoAmIResponse;
import org.whispersystems.signalservice.internal.util.StaticCredentialsProvider;

import java.io.IOException;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * The main interface for creating, registering, and
 * managing a Signal Service account.
 *
 * @author Moxie Marlinspike
 */
public class SignalServiceAccountManager {

  private static final String TAG = SignalServiceAccountManager.class.getSimpleName();

  private final PushServiceSocket                      pushServiceSocket;
  private final @Nullable GroupsV2Operations           groupsV2Operations;
  private final SignalServiceConfiguration             configuration;
  private final SignalWebSocket.AuthenticatedWebSocket authWebSocket;
  private final AccountApi                             accountApi;
  private final GroupAvatarUploader                    groupAvatarUploader;

  /**
   * Construct a SignalServiceAccountManager.
   * @param configuration The URL for the Signal Service.
   * @param aci The Signal Service ACI.
   * @param pni The Signal Service PNI.
   * @param e164 The Signal Service phone number.
   * @param password A Signal Service password.
   * @param signalAgent A string which identifies the client software.
   */
  public static SignalServiceAccountManager createWithStaticCredentials(SignalServiceConfiguration configuration,
                                                                        ACI aci,
                                                                        PNI pni,
                                                                        String e164,
                                                                        int deviceId,
                                                                        String password,
                                                                        String signalAgent,
                                                                        boolean automaticNetworkRetry,
                                                                        int maxGroupSize)
  {
    StaticCredentialsProvider credentialProvider = new StaticCredentialsProvider(aci, pni, e164, deviceId, password);
    /* The zk group parameters are a constant of the build, and this build has none:
       BuildConfig.ZKGROUP_SERVER_PUBLIC_PARAMS is "". Parsing an empty ServerPublicParams throws
       InvalidInputException from the native side, libsignal's FilterExceptions turns that into
       "AssertionError: Unexpected checked exception class ...", and because this constructor runs
       inside AccountManagerFactory.createUnauthenticated it took the whole registration with it:
       the chat could never open. Registration is one-to-one messaging and uses no groups, so the
       operations are built when something asks for them - and asking in a build without the
       parameters is a clear error instead of an AssertionError at sign-up. */
    GroupsV2Operations        gv2Operations      = hasZkGroupParams(configuration)
        ? new GroupsV2Operations(ClientZkOperations.create(configuration), maxGroupSize)
        : null;

    return new SignalServiceAccountManager(
        null,
        null,
        new PushServiceSocket(configuration, credentialProvider, signalAgent, automaticNetworkRetry),
        null,
        gv2Operations
    );
  }

  public SignalServiceAccountManager(@Nullable SignalWebSocket.AuthenticatedWebSocket authWebSocket,
                                     @Nullable AccountApi accountApi,
                                     @Nonnull PushServiceSocket pushServiceSocket,
                                     @Nullable GroupAvatarUploader groupAvatarUploader,
                                     @Nonnull GroupsV2Operations groupsV2Operations) {
    this.authWebSocket       = authWebSocket;
    this.accountApi          = accountApi;
    this.groupAvatarUploader = groupAvatarUploader;
    this.groupsV2Operations  = groupsV2Operations;
    this.pushServiceSocket   = pushServiceSocket;
    this.configuration       = pushServiceSocket.getConfiguration();
  }

  /** Whether this build carries the zk group server parameters at all. Empty is the normal case here. */
  public static boolean hasZkGroupParams(@Nonnull SignalServiceConfiguration configuration) {
    byte[] params = configuration.getZkGroupServerPublicParams();
    return params != null && params.length > 0;
  }

  public SecureValueRecoveryV2 getSecureValueRecoveryV2(String mrEnclave) {
    return new SecureValueRecoveryV2(configuration, mrEnclave, authWebSocket);
  }

  public SecureValueRecoveryV3 getSecureValueRecoveryV3(Network network) {
    return new SecureValueRecoveryV3(network, authWebSocket);
  }

  public WhoAmIResponse getWhoAmI() throws IOException {
    return NetworkResultUtil.toBasicLegacy(accountApi.whoAmI());
  }

  /**
   * Request a push challenge. A number will be pushed to the GCM (FCM) id. This can then be used
   * during SMS/call requests to bypass the CAPTCHA.
   *
   * @param gcmRegistrationId The GCM (FCM) id to use.
   * @param sessionId         The session to request a push for.
   * @throws IOException
   */
  public void requestRegistrationPushChallenge(String sessionId, String gcmRegistrationId) throws IOException {
    pushServiceSocket.requestPushChallenge(sessionId, gcmRegistrationId);
  }

  public void checkNetworkConnection() throws IOException {
    this.pushServiceSocket.pingStorageService();
  }

  public void cancelInFlightRequests() {
    this.pushServiceSocket.cancelInFlightRequests();
  }

  public GroupsV2Api getGroupsV2Api() {
    if (groupsV2Operations == null) {
      throw new IllegalStateException("this build has no zk group parameters; groups are not available");
    }
    return new GroupsV2Api(authWebSocket, pushServiceSocket, groupAvatarUploader, groupsV2Operations);
  }

  public RegistrationApi getRegistrationApi() {
    return new RegistrationApi(pushServiceSocket);
  }
}
