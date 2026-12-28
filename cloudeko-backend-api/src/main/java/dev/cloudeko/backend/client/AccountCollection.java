package dev.cloudeko.backend.client;

import dev.cloudeko.backend.client.impl.RecordType;
import java.util.Objects;

/**
 * The accounts of the installation. {@link Backend#accounts(String)} returns them.
 *
 * <p>
 * An account is a record like any other, so the methods of {@link RecordCollection} work here too. This class adds what
 * only an account has: a first password, and an {@link AccountReference} for its passwords, sessions, and factors.
 *
 * <pre>{@code
 * AccountCollection<JsonObject> users = backend.accounts("users");
 *
 * users.create(new JsonObject().put("username", "anne"), password).save();
 * }</pre>
 *
 * <p>
 * An account that is created without a password cannot sign in with one until it is set with
 * {@link AccountReference#setPassword(String)} or recovered by the person.
 *
 * @param <M> the type of the accounts: {@code JsonObject}, or a message from a proto file
 */
public class AccountCollection<M> extends RecordCollection<M> {

  AccountCollection(Backend backend, RecordType<M> type) {
    super(backend, type);
  }

  @Override
  public AccountReference<M> record(String id) {
    return new AccountReference<>(this, id);
  }

  /**
   * Creates an account with a password when the returned request is saved. Saving fails with {@code ALREADY_EXISTS}
   * when another account has the same id, username, or email address.
   *
   * @param record the new account
   * @param password the password, with 8 to 128 characters
   * @return the request, which completes with the account as it was stored
   */
  public WriteRequest<M> create(M record, String password) {
    return create(record, Objects.requireNonNull(password, "password"), false);
  }

  /**
   * Creates an account with a password when the returned request is saved, unless another account has the same id,
   * username, or email address. The existing account then keeps its password. An application can call this at every
   * start to make sure that its first administrator exists.
   *
   * @param record the new account
   * @param password the password, with 8 to 128 characters
   * @return the request, which completes with the account as it was stored, or with {@code null} when there was one
   * already
   */
  public WriteRequest<M> createIfAbsent(M record, String password) {
    return create(record, Objects.requireNonNull(password, "password"), true);
  }
}
