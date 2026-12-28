package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccountServiceGrpcClient;
import dev.cloudeko.backend.api.v1.ListBindingsRequest;
import dev.cloudeko.backend.api.v1.RequireNewPasswordRequest;
import dev.cloudeko.backend.api.v1.SetPasswordRequest;
import io.vertx.core.Future;

/**
 * A reference to one account by its id. {@link AccountCollection#record(String)} returns it.
 *
 * <p>
 * In addition to the methods of every {@link RecordReference}, it manages the password, the sessions, and the factors
 * of the account. An account can use these methods only when a {@link Rule} of the collection allows it the action
 * {@link Rule.Action#MANAGE}.
 *
 * @param <M> the type of the account: {@code JsonObject}, or a message from a proto file
 */
public class AccountReference<M> extends RecordReference<M> {

  AccountReference(AccountCollection<M> collection, String id) {
    super(collection, id);
  }

  /**
   * Sets the password of the account and ends all of its sessions.
   *
   * @param password the new password, with 8 to 128 characters
   * @return a future that completes when the password is set
   */
  public Future<Void> setPassword(String password) {
    return backend.send(AccountServiceGrpcClient.SetPassword, SetPasswordRequest.newBuilder().setAccount(getId())
        .setPassword(password).build()).mapEmpty();
  }

  /**
   * Makes the password of the account expire now, and ends all of its sessions. The person then chooses a new password
   * at the next sign-in. A password that is set with {@link #setPassword(String)} does not expire.
   *
   * @return a future that completes when the sessions have ended, or fails with {@code FAILED_PRECONDITION} when the
   * account has no password
   */
  public Future<Void> requireNewPassword() {
    return backend.send(AccountServiceGrpcClient.RequireNewPassword, RequireNewPasswordRequest.newBuilder().setAccount(
        getId()).build()).mapEmpty();
  }

  /**
   * Disables the account. This ends all of its sessions, and the person cannot sign in until the account is
   * {@linkplain #enable() enabled} again.
   *
   * @return a future that completes with the account as it was stored
   */
  public Future<M> disable() {
    return update().set("disabled", true).save();
  }

  /**
   * Enables the account after {@link #disable()}, so that the person can sign in again.
   *
   * @return a future that completes with the account as it was stored
   */
  public Future<M> enable() {
    return update().set("disabled", false).save();
  }

  /**
   * Returns a reference to one session of the account. This method makes no call.
   *
   * @param id the id of the session
   * @return the reference
   */
  public SessionReference session(String id) {
    return new SessionReference(backend, getId(), id);
  }

  /**
   * Returns the sessions of the account. This method makes no call.
   *
   * @return the sessions
   */
  public SessionCollection sessions() {
    return new SessionCollection(backend, getId());
  }

  /**
   * Returns a reference to one factor of the account, such as a passkey. This method makes no call.
   *
   * @param id the id of the factor
   * @return the reference
   */
  public FactorReference factor(String id) {
    return new FactorReference(backend, getId(), id);
  }

  /**
   * Returns the factors of the account, such as its authenticator app and its passkeys. This method makes no call.
   *
   * @return the factors
   */
  public FactorCollection factors() {
    return new FactorCollection(backend, getId());
  }

  /**
   * Returns the bindings of the account, which show the roles that it has, and where. This method makes no call.
   *
   * @return the bindings
   */
  public BindingCollection bindings() {
    return new BindingCollection(backend, ListBindingsRequest.newBuilder().setAccount(getId()).build());
  }
}
