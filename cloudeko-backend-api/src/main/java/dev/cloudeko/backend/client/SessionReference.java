package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccountServiceGrpcClient;
import dev.cloudeko.backend.api.v1.EndSessionRequest;
import io.vertx.core.Future;
import java.util.Objects;

public class SessionReference {

  private final Backend backend;
  private final String account;
  private final String id;

  SessionReference(Backend backend, String account, String id) {
    this.backend = backend;
    this.account = account;
    this.id = Objects.requireNonNull(id, "id");
  }

  /**
   * Returns the id of the session.
   *
   * @return the id
   */
  public String getId() {
    return id;
  }

  /**
   * Ends the session. The person has to sign in again on this device.
   *
   * @return a future that completes with {@code true} when the session has ended, or {@code false} when the account has
   * no such session
   */
  public Future<Boolean> end() {
    return backend.delete(AccountServiceGrpcClient.EndSession, EndSessionRequest.newBuilder().setAccount(account)
        .setSession(id).build());
  }
}
