package dev.cloudeko.backend.signin.internal;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.GetFlowRequest;
import dev.cloudeko.backend.api.v1.StartFlowRequest;
import io.vertx.core.Future;

/**
 * The flows with which people sign in, recover or change their password, and add factors.
 *
 * <p>
 * A login page starts a flow and then continues it with one credential at a time, until its status is
 * {@code COMPLETE}. Each call returns the flow with its new revision and the challenges of the next step.
 *
 * <p>
 * A flow that changes a signed-in account requires an access token of this account in every call. With the token of
 * another account, a call fails with {@code NOT_FOUND}.
 */
public interface FlowService {

  /**
   * Starts a flow of the definition in the request, such as {@code sign-in}. It fails with {@code NOT_FOUND} when there
   * is no such definition.
   */
  Future<AuthenticationFlow> startFlow(StartFlowRequest request);

  /**
   * Returns a flow at its current step. It fails with {@code NOT_FOUND} when the flow does not exist or has expired.
   */
  Future<AuthenticationFlow> getFlow(GetFlowRequest request);

  /**
   * Checks the credential in the request and moves the flow to its next step. It fails with {@code PERMISSION_DENIED}
   * when the credential is wrong, and the same step then accepts another one. It fails with {@code ABORTED} when the
   * flow has another revision than the request, and with {@code RESOURCE_EXHAUSTED} after too many wrong credentials.
   */
  Future<AuthenticationFlow> continueFlow(ContinueFlowRequest request);
}
