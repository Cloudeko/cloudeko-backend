package dev.cloudeko.backend.signin.internal;

import dev.cloudeko.backend.storage.v1.FlowEntity;

/**
 * A sign-in that a client application has requested. The request is valid: the client application is registered, and it
 * is allowed to request the scope.
 */
public sealed interface SignInRequest {

  String client();

  String scope();

  /**
   * Returns a flow with the values of the request.
   */
  FlowEntity toFlow();

  /**
   * Reads the request of a flow.
   */
  static SignInRequest create(FlowEntity flow) {
    return flow.getUserCode().isEmpty()
        ? new BrowserSignIn(flow.getClient(), flow.getRedirectUrl(), flow.getScope(), flow.getState(), flow.getNonce(),
            flow.getCodeChallenge())
        : new DeviceSignIn(flow.getClient(), flow.getScope(), flow.getUserCode());
  }

  /**
   * A sign-in to an application in the browser, with OpenID Connect. The browser returns to the redirect URL.
   */
  record BrowserSignIn(String client, String redirectUrl, String scope, String state, String nonce, String codeChallenge)
      implements SignInRequest {

    @Override
    public FlowEntity toFlow() {
      return FlowEntity.newBuilder().setClient(client).setRedirectUrl(redirectUrl).setScope(scope).setState(state)
          .setNonce(nonce).setCodeChallenge(codeChallenge).build();
    }
  }

  /**
   * A sign-in to an application on another device, which shows the user code.
   */
  record DeviceSignIn(String client, String scope, String userCode) implements SignInRequest {

    @Override
    public FlowEntity toFlow() {
      return FlowEntity.newBuilder().setClient(client).setScope(scope).setUserCode(userCode).build();
    }
  }
}
