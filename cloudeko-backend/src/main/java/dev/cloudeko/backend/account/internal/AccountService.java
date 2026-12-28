package dev.cloudeko.backend.account.internal;

import io.vertx.core.Future;

import java.util.Optional;

/**
 * Finds accounts, which are the records of the collection for accounts. There are none until a service has saved such
 * a collection.
 */
public interface AccountService {

  /**
   * Finds an account by its id.
   */
  Future<Optional<Account>> find(String id);

  /**
   * Returns an account by its id. It fails with {@code NOT_FOUND} when the account does not exist.
   */
  Future<Account> get(String id);

  /**
   * Finds an account by what the person enters at the sign-in, which is a username or an email address.
   */
  Future<Optional<Account>> findByIdentifier(String identifier);
}
