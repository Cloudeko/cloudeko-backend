package dev.cloudeko.backend.account.internal;

import dev.cloudeko.backend.api.v1.Factor;
import dev.cloudeko.backend.api.v1.Session;
import io.vertx.core.Future;

import java.util.List;

/**
 * Manages the credentials and the sessions of accounts. Each method except {@link #create} and {@link #delete} fails
 * with {@code NOT_FOUND} when the account does not exist.
 */
public interface AccountAdministration {

  /**
   * Creates the credentials of a new account.
   *
   * @param password the password, or an empty string for an account without one
   */
  Future<Void> create(String account, String password);

  /**
   * Ends the sessions of an account that no longer exists, and deletes its credentials.
   */
  Future<Void> delete(String account);

  /**
   * Sets the password of an account and ends its sessions. It fails with {@code INVALID_ARGUMENT} when the password
   * is too short or too long.
   */
  Future<Void> setPassword(String account, String password);

  /**
   * Requires a new password at the next sign-in of an account, and ends its sessions. It fails with
   * {@code FAILED_PRECONDITION} when the account has no password.
   */
  Future<Void> requireNewPassword(String account);

  /**
   * Lists the sessions of an account.
   */
  Future<List<Session>> listSessions(String account);

  /**
   * Ends one session of an account. It fails with {@code NOT_FOUND} when the account does not have this session.
   */
  Future<Void> endSession(String account, String session);

  /**
   * Ends every session of an account.
   */
  Future<Void> endSessions(String account);

  /**
   * Lists the factors with which an account can sign in.
   */
  Future<List<Factor>> listFactors(String account);

  /**
   * Deletes a factor of an account. It fails with {@code NOT_FOUND} when the account does not have this factor, and
   * with {@code FAILED_PRECONDITION} when the account cannot sign in without it.
   */
  Future<Void> deleteFactor(String account, String factor);
}
