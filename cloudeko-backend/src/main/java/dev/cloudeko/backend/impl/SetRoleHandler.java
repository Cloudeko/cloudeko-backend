package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.SetRoleRequest;
import dev.cloudeko.backend.permission.internal.RoleService;
import io.vertx.core.Future;

class SetRoleHandler extends UnaryHandler<SetRoleRequest, Empty> {

  private final RoleService roles;

  SetRoleHandler(RoleService roles) {
    this.roles = roles;
  }

  @Override
  protected Future<Empty> respond(SetRoleRequest request) {
    return roles.set(getUser(), request.getRole()).map(Empty.getDefaultInstance());
  }
}
