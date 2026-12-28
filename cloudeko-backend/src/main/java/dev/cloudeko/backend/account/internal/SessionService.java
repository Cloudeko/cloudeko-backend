package dev.cloudeko.backend.account.internal;

import io.vertx.core.Future;
import java.util.List;
import java.util.Optional;

public interface SessionService {

  /**
   * Returns the event bus address of the message that is sent when a session ends.
   */
  String getAddress(String id);

  /**
   * Stores the session that a sign-in has started.
   */
  Future<Void> create(String account, String id);

  /**
   * Finds a session by its id. It does not find a session that has expired.
   */
  Future<Optional<Session>> find(String id);

  /**
   * Finds the session of a browser by the secret in its cookie, and extends the session.
   */
  Future<Optional<Session>> findByCookie(Secret secret);

  /**
   * Sets the secret in the cookie of the browser that uses a session. The previous secret does not find the session
   * anymore.
   */
  Future<Void> setCookie(String id, Secret secret);

  /**
   * Moves the expiry of a session into the future, up to the longest time that a session can last.
   */
  Future<Void> extend(Session session);

  /**
   * Lists the sessions of an account.
   */
  Future<List<Session>> listByAccount(String account);

  /**
   * Ends a session. Its tokens are then not valid anymore, and its watches fail.
   */
  Future<Void> end(String id);

  /**
   * Ends every session of an account.
   */
  Future<Void> endByAccount(String account);
}
