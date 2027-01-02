package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AuthenticationServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.StartFlowRequest;
import io.vertx.core.Future;

public class FlowCollection {

  private final Backend backend;

  FlowCollection(Backend backend) {
    this.backend = backend;
  }

  /**
   * Starts a flow for a person who is not signed in:
   *
   * <ul>
   * <li>{@code sign-in} signs the person in.
   * <li>{@code recover-password} sets a new password, after the person enters a code that the application sends them.
   * It ends every session of the account and does not sign the person in.
   * </ul>
   *
   * @param definition the name of the flow
   * @return a future that completes with the flow, or fails with {@code NOT_FOUND} when no flow has this name
   */
  public Future<Flow> start(String definition) {
    return start(definition, "");
  }

  /**
   * Starts a flow that changes how a person signs in. The person must be signed in:
   *
   * <ul>
   * <li>{@code change-password} sets a new password and ends every session of the account.
   * <li>{@code add-totp} adds an authenticator app.
   * <li>{@code add-passkey} adds a passkey.
   * <li>{@code add-provider} links an account at an identity provider, such as Google.
   * <li>{@code add-recovery-codes} creates new recovery codes, which replace the previous ones.
   * </ul>
   *
   * @param definition the name of the flow
   * @param accessToken the access token of the person
   * @return a future that completes with the flow, or fails with {@code NOT_FOUND} when no flow has this name
   */
  public Future<Flow> start(String definition, String accessToken) {
    return backend.send(AuthenticationServiceGrpcClient.StartFlow, StartFlowRequest.newBuilder().setDefinition(definition)
        .setAccessToken(accessToken).build()).map(flow -> new Flow(backend, flow, accessToken, Device.getDefaultInstance()));
  }
}
