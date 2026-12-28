package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.DeleteRoleRequest;
import dev.cloudeko.backend.permission.internal.RoleService;
import io.vertx.core.Future;

class DeleteRoleHandler extends UnaryHandler<DeleteRoleRequest, Empty> {

  private final RoleService roles;

  DeleteRoleHandler(RoleService roles) {
    this.roles = roles;
  }

  @Override
  protected Future<Empty> respond(DeleteRoleRequest request) {
    return roles.delete(getUser(), request.getId()).map(Empty.getDefaultInstance());
  }
}
