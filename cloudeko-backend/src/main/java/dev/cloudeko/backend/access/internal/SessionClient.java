package dev.cloudeko.backend.access.internal;

import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.iam.authentication.v1.TokenSet;
import io.vertx.core.Future;
import java.util.List;
import java.util.Optional;

public interface SessionClient {

  /**
   * Returns the event bus address of the message that is sent when a session ends or expires.
   */
  String getAddress(String id);

  /**
   * Checks an access token and returns its session. It fails with {@code UNAUTHENTICATED} when the token is not valid
   * or the session has ended.
   */
  Future<Session> authenticate(String accessToken);

  /**
   * Exchanges a refresh token for new tokens of the same session, and extends the session. It fails with
   * {@code UNAUTHENTICATED} when the token is not valid or the session has ended.
   *
   * @param device the device that the session has from now on, or an empty message to keep the current one
   */
  Future<Tokens> refresh(String refreshToken, Device device);

  /**
   * Finds a session by its id. It does not find a session that has ended or expired.
   */
  Future<Optional<Session>> find(String id);

  /**
   * Finds the session of a browser by its cookie, and extends the session.
   */
  Future<Optional<Session>> findByCookie(Secret cookie);

  /**
   * Creates the cookie for the browser that uses a session. The previous cookie does not find the session anymore.
   */
  Future<Secret> createCookie(String id);

  /**
   * Assigns a session to a client application on a device without a browser. The session then has no device until this
   * one refreshes it.
   */
  Future<Void> setClient(String id, String client, String scope);

  /**
   * Lists the sessions of an account, the oldest first.
   */
  Future<List<dev.cloudeko.backend.api.v1.Session>> listByAccount(String account);

  /**
   * Ends a session. Its tokens are then not valid anymore, and its watches fail. This has no effect when the session
   * has already ended.
   */
  Future<Void> end(String id);

  /**
   * Ends every session of an account.
   */
  Future<Void> endByAccount(String account);

  /**
   * Converts the tokens that Cloudeko IAM has issued for a sign-in.
   */
  Tokens toTokens(TokenSet tokens);
}
