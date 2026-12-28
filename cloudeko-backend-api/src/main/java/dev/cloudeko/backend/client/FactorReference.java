package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccountServiceGrpcClient;
import dev.cloudeko.backend.api.v1.DeleteFactorRequest;
import io.vertx.core.Future;
import java.util.Objects;

public class FactorReference {

  private final Backend backend;
  private final String account;
  private final String id;

  FactorReference(Backend backend, String account, String id) {
    this.backend = backend;
    this.account = account;
    this.id = Objects.requireNonNull(id, "id");
  }

  /**
   * Returns the id of the factor.
   *
   * @return the id
   */
  public String getId() {
    return id;
  }

  /**
   * Deletes the factor. For example, an administrator does this when someone has lost the phone with their
   * authenticator app.
   *
   * @return a future that completes with {@code true} when the factor was deleted, or {@code false} when the account
   * has no such factor. It fails with {@code FAILED_PRECONDITION} when it is the last factor that the person can sign
   * in with
   */
  public Future<Boolean> delete() {
    return backend.delete(AccountServiceGrpcClient.DeleteFactor, DeleteFactorRequest.newBuilder().setAccount(account)
        .setFactor(id).build());
  }
}
