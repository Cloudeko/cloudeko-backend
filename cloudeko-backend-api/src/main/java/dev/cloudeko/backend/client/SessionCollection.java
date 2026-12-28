package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccountServiceGrpcClient;
import dev.cloudeko.backend.api.v1.EndSessionsRequest;
import dev.cloudeko.backend.api.v1.ListSessionsRequest;
import dev.cloudeko.backend.api.v1.ListSessionsResponse;
import dev.cloudeko.backend.api.v1.Session;
import io.vertx.core.Future;
import java.util.List;

public class SessionCollection {

  private final Backend backend;
  private final String account;

  SessionCollection(Backend backend, String account) {
    this.backend = backend;
    this.account = account;
  }

  /**
   * Lists the sessions of the account that have not ended.
   *
   * @return a future that completes with the sessions
   */
  public Future<List<Session>> list() {
    return backend.send(AccountServiceGrpcClient.ListSessions, ListSessionsRequest.newBuilder().setAccount(account)
        .build()).map(ListSessionsResponse::getSessionsList);
  }

  /**
   * Ends all sessions of the account, so the person has to sign in again on every device.
   *
   * @return a future that completes when the sessions have ended
   */
  public Future<Void> end() {
    return backend.send(AccountServiceGrpcClient.EndSessions, EndSessionsRequest.newBuilder().setAccount(account).build())
        .mapEmpty();
  }
}
