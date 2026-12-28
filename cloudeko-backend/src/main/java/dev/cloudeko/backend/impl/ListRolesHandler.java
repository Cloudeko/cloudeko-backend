package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.ListRolesRequest;
import dev.cloudeko.backend.api.v1.ListRolesResponse;
import dev.cloudeko.backend.permission.internal.RoleService;
import io.vertx.core.Future;

class ListRolesHandler extends UnaryHandler<ListRolesRequest, ListRolesResponse> {

  private final RoleService roles;

  ListRolesHandler(RoleService roles) {
    this.roles = roles;
  }

  @Override
  protected Future<ListRolesResponse> respond(ListRolesRequest request) {
    return roles.list(getUser()).map(list -> ListRolesResponse.newBuilder().addAllRoles(list).build());
  }
}
