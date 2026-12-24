package org.whispersystems.signalservice.api.groupsv2;

import org.signal.libsignal.zkgroup.InvalidInputException;
import org.signal.libsignal.zkgroup.ServerPublicParams;
import org.signal.libsignal.zkgroup.auth.ClientZkAuthOperations;
import org.signal.libsignal.zkgroup.profiles.ClientZkProfileOperations;
import org.signal.libsignal.zkgroup.receipts.ClientZkReceiptOperations;
import org.signal.network.config.SignalServiceConfiguration;

/**
 * Contains access to all ZK group operations for the client.
 * <p>
 * Authorization and profile operations.
 */
public final class ClientZkOperations {

  /* OURS: nothing is parsed until something asks for it.

     This build carries no zk group parameters (BuildConfig.ZKGROUP_SERVER_PUBLIC_PARAMS is ""), and
     parsing an empty blob throws InvalidInputException. That used to happen in create(), which the
     dependency graph calls while the network is starting, so registration ended with

         store:write: AssertionError: Unexpected checked exception class
         org.signal.libsignal.zkgroup.InvalidInputException at provideClientZkOperations

     Groups, profiles and zk receipts do not exist in this app, so the honest thing is for the
     objects to be built only when one of those is actually attempted - and then to say plainly that
     this build has no parameters, instead of an AssertionError from inside libsignal. */
  private final SignalServiceConfiguration configuration;
  private final ServerPublicParams         givenServerPublicParams;

  private ServerPublicParams        serverPublicParams;
  private ClientZkAuthOperations    clientZkAuthOperations;
  private ClientZkProfileOperations clientZkProfileOperations;
  private ClientZkReceiptOperations clientZkReceiptOperations;

  public ClientZkOperations(ServerPublicParams serverPublicParams) {
    this.configuration           = null;
    this.givenServerPublicParams = serverPublicParams;
  }

  private ClientZkOperations(SignalServiceConfiguration configuration) {
    this.configuration           = configuration;
    this.givenServerPublicParams = null;
  }

  public static ClientZkOperations create(SignalServiceConfiguration configuration) {
    return new ClientZkOperations(configuration);
  }

  private synchronized ServerPublicParams params() {
    if (serverPublicParams == null) {
      if (givenServerPublicParams != null) {
        serverPublicParams = givenServerPublicParams;
      } else {
        try {
          serverPublicParams = new ServerPublicParams(configuration.getZkGroupServerPublicParams());
        } catch (InvalidInputException e) {
          throw new IllegalStateException("This build carries no zk group parameters: groups, profiles and zk receipts are not available in it.", e);
        }
      }
    }
    return serverPublicParams;
  }

  public synchronized ClientZkAuthOperations getAuthOperations() {
    if (clientZkAuthOperations == null) {
      clientZkAuthOperations = new ClientZkAuthOperations(params());
    }
    return clientZkAuthOperations;
  }

  public synchronized ClientZkProfileOperations getProfileOperations() {
    if (clientZkProfileOperations == null) {
      clientZkProfileOperations = new ClientZkProfileOperations(params());
    }
    return clientZkProfileOperations;
  }

  public synchronized ClientZkReceiptOperations getReceiptOperations() {
    if (clientZkReceiptOperations == null) {
      clientZkReceiptOperations = new ClientZkReceiptOperations(params());
    }
    return clientZkReceiptOperations;
  }

  public ServerPublicParams getServerPublicParams() {
    return params();
  }
}
