package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccessServiceGrpcClient;
import dev.cloudeko.backend.api.v1.ListRolesRequest;
import dev.cloudeko.backend.api.v1.ListRolesResponse;
import dev.cloudeko.backend.api.v1.Role;
import io.vertx.core.Future;
import java.util.List;

public class RoleCollection {

  private final Backend backend;

  RoleCollection(Backend backend) {
    this.backend = backend;
  }

  /**
   * Lists all roles with their permissions. An account needs the permission {@code roles.get} on the installation.
   *
   * @return a future that completes with the roles, sorted by id
   */
  public Future<List<Role>> list() {
    return backend.send(AccessServiceGrpcClient.ListRoles, ListRolesRequest.getDefaultInstance()).map(
        ListRolesResponse::getRolesList);
  }
}
