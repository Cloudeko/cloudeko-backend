package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AuthenticationServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.GetFlowRequest;
import io.vertx.core.Future;
import java.util.Objects;

/**
 * A reference to a flow that was started before. {@link Authentication#flow(String)} returns it.
 *
 * <p>
 * A web application needs this because each step is a separate request: the login page keeps the id of the flow, and the
 * server uses it to continue.
 *
 * <p>
 * The backend returns some parts of a flow only once, in the response that creates them. They are missing when the flow
 * is read again: {@link Flow#getTokens()}, {@link Flow#getRedirectUrl()}, {@link Flow#getDeliveries()}, and
 * {@link Flow#getRecoveryCodes()}.
 */
public class FlowReference {

  private final Backend backend;
  private final String id;

  FlowReference(Backend backend, String id) {
    this.backend = backend;
    this.id = Objects.requireNonNull(id, "id");
  }

  /**
   * Returns the id of the flow.
   *
   * @return the id
   */
  public String getId() {
    return id;
  }

  /**
   * Reads a flow that was started with {@link FlowCollection#start(String)}.
   *
   * @return a future that completes with the flow, or fails with {@code NOT_FOUND} when it does not exist or has
   * expired
   */
  public Future<Flow> get() {
    return get("");
  }

  /**
   * Reads a flow that was started with {@link FlowCollection#start(String, String)}.
   *
   * @param accessToken the access token of the person who started the flow
   * @return a future that completes with the flow, or fails with {@code NOT_FOUND} when it does not exist, has expired,
   * or belongs to another account
   */
  public Future<Flow> get(String accessToken) {
    return backend.send(AuthenticationServiceGrpcClient.GetFlow, GetFlowRequest.newBuilder().setId(id).setAccessToken(
        accessToken).build()).map(flow -> new Flow(backend, flow, accessToken, Device.getDefaultInstance()));
  }
}
