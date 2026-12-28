package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.CheckPermissionsRequest;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import io.vertx.core.Future;
import java.util.Set;

public class PermissionCollection {

  private final Backend backend;
  private final CheckPermissionsRequest request;

  PermissionCollection(Backend backend, CheckPermissionsRequest request) {
    this.backend = backend;
    this.request = request;
  }

  /**
   * Lists every permission that the account has on the record. A user interface can use this to show only the actions
   * that are possible.
   *
   * @return a future that completes with the permissions
   */
  public Future<Set<String>> list() {
    return backend.send(RecordServiceGrpcClient.CheckPermissions, request).map(response -> Set.copyOf(response
        .getPermissionsList()));
  }
}
