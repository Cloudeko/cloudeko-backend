package dev.cloudeko.backend.openid.internal;

import com.nimbusds.oauth2.sdk.device.DeviceAuthorizationSuccessResponse;
import com.nimbusds.oauth2.sdk.device.DeviceCode;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.signin.internal.SignInService;
import dev.cloudeko.backend.storage.v1.DeviceAuthorizationEntity;
import io.vertx.core.Future;
import java.util.Optional;

/**
 * Signs people in to client applications on devices without a browser, such as a command-line tool on a server.
 *
 * <p>
 * The device gets two codes from {@link #create}. It shows the user code to the person, and keeps the device code
 * secret. The person opens a page on any other device, enters the user code, and signs in with {@link SignInService}.
 * In the meantime, the device calls {@link #redeem} with the device code every few seconds.
 */
public interface DeviceAuthorizationService {

  /**
   * Creates the codes for a client application, and returns the response for its device. The codes are valid for 15 min.
   */
  Future<DeviceAuthorizationSuccessResponse> create(String client, String scope);

  /**
   * Finds a request by the user code that a person has entered. Lowercase letters and a missing hyphen are accepted. It
   * does not find a request that has expired or that a person has already signed in for.
   */
  Future<Optional<DeviceAuthorizationEntity>> find(String userCode);

  /**
   * Redeems the device code and returns the refresh token of the new session. This works once. It fails with
   * {@code authorization_pending} until the person has signed in, with {@code expired_token} when the code is wrong or
   * has expired, and with {@code invalid_grant} when the code belongs to another client application.
   */
  Future<Secret> redeem(String client, DeviceCode code);
}
