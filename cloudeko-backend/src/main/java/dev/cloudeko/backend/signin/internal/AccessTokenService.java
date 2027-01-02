package dev.cloudeko.backend.signin.internal;

import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Tokens;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.AuthenticationProvider;
import io.vertx.ext.auth.authentication.Credentials;

/**
 * Checks and refreshes the access tokens that an account gets when it signs in. A method fails with
 * {@code UNAUTHENTICATED} when the token is not valid, the session has ended, or the account is disabled.
 */
public interface AccessTokenService extends AuthenticationProvider {

  String TYPE = "at+jwt";

  /**
   * Returns the session of an access token.
   */
  Future<Session> getSessionByToken(String accessToken);

  /**
   * Returns a session by its id.
   */
  Future<Session> getSession(String id);

  /**
   * Exchanges a refresh token for new tokens of the same session, and extends the session.
   *
   * @param device the device that the session has from now on, or an empty message to keep the current one
   */
  Future<Tokens> refresh(String refreshToken, Device device);

  /**
   * Ends the session of an access token.
   */
  Future<Void> signOut(String accessToken);

  /**
   * Returns the account of an access token. The principal has the id of the account as {@code sub}, the id of the
   * session as {@code sid}, and the time of the sign-in as {@code auth_time}.
   */
  @Override
  Future<User> authenticate(Credentials credentials);
}
