package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.GetRoleRequest;
import dev.cloudeko.backend.api.v1.Role;
import dev.cloudeko.backend.permission.internal.RoleService;
import io.vertx.core.Future;

class GetRoleHandler extends UnaryHandler<GetRoleRequest, Role> {

  private final RoleService roles;

  GetRoleHandler(RoleService roles) {
    this.roles = roles;
  }

  @Override
  protected Future<Role> respond(GetRoleRequest request) {
    return roles.get(getUser(), request.getId());
  }
}
