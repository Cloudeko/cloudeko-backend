package dev.cloudeko.backend.signin.internal;

import dev.cloudeko.backend.account.internal.Secret;
import io.vertx.core.Future;
import java.util.Optional;

/**
 * Signs people in to client applications.
 *
 * <p>
 * A {@link SignInRequest} describes who requested the sign-in. The sign-in has three steps:
 *
 * <ol>
 * <li>{@link #start} creates a flow for the request, and the browser opens the login page with it.
 * <li>The login page continues the flow with {@link FlowService}. When the person signs in at an identity provider, the
 * browser leaves the login page, and {@link #findFlow} finds the flow to which it returns.
 * <li>When the flow is complete, the browser returns with a completion code, and {@link #complete} returns the sign-in.
 * </ol>
 *
 * <p>
 * The browser has a secret in a cookie from the first step to the last. The last step requires this secret and the
 * completion code, so nobody can start a sign-in and have another person complete it.
 */
public interface SignInService {

  /**
   * Starts a sign-in and returns the id of its flow.
   */
  Future<String> start(SignInRequest request, Secret browserSecret);

  /**
   * Finds the flow that sent the browser to an identity provider with this state, and returns its id.
   */
  Future<Optional<String>> findFlow(String providerState);

  /**
   * Completes a sign-in. This works once for each completion code. When the request came from a device, the device can
   * then get its tokens. Returns an empty optional when one of the secrets is wrong, the flow or the code of the device
   * has expired, the session has ended, or the account is disabled.
   */
  Future<Optional<SignIn>> complete(String flow, Secret browserSecret, Secret completionCode);
}
