package dev.cloudeko.backend.access.internal;

import dev.cloudeko.iam.Iam;

public interface IamServer {
  /**
   * Returns the Cloudeko IAM that runs inside the backend.
   */
  Iam getIam();

  /**
   * Returns the client that checks permissions.
   */
  AccessClient getAccessClient();

  /**
   * Returns the client for roles.
   */
  RoleClient getRoleClient();

  /**
   * Returns the client for bindings.
   */
  BindingClient getBindingClient();

  /**
   * Returns the client for the credentials of accounts.
   */
  AccountClient getAccountClient();

  /**
   * Returns the client for the sessions of accounts.
   */
  SessionClient getSessionClient();

  /**
   * Returns the client that checks and changes credentials.
   */
  ExchangeClient getExchangeClient();

  /**
   * Returns the client that signs and verifies tokens.
   */
  KeyClient getKeyClient();
}
