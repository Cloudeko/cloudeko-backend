package dev.cloudeko.backend.permission.impl;

import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.access.internal.IamServer;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.access.internal.RoleClient;
import dev.cloudeko.backend.api.v1.Role;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.permission.internal.BindingService;
import dev.cloudeko.backend.permission.internal.PermissionService;
import dev.cloudeko.backend.permission.internal.RoleService;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public class RoleServiceImpl implements RoleService {

  private static final int MAX_PERMISSIONS = 500;
  private final Vertx vertx;
  private final RoleClient roles;
  private final BindingClient bindings;
  private final PermissionService permissions;
  private final CollectionCatalog catalog;

  public RoleServiceImpl(Vertx vertx, IamServer iam, PermissionService permissions, CollectionCatalog catalog) {
    this.vertx = vertx;
    this.roles = iam.getRoleClient();
    this.bindings = iam.getBindingClient();
    this.permissions = permissions;
    this.catalog = catalog;
  }

  @Override
  public Future<Void> set(User user, Role role) {
    if (role.getPermissionsCount() > MAX_PERMISSIONS) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'permissions' of a role can have at most "
          + MAX_PERMISSIONS + " permissions.");
    }
    List<String> names = role.getPermissionsList().stream().distinct().toList();
    return checkPermission(user, "roles.update")
        .compose(_ -> withBindingLock(() -> roles.find(role.getId()).compose(current -> {
          List<String> currentPermissions = current.map(Role::getPermissionsList).<List<String>> map(List::copyOf)
              .orElse(List.of());
          List<String> newPermissions = names.stream().filter(permission -> !currentPermissions.contains(permission)).toList();
          checkPermissionsExist(newPermissions);
          return permissions.checkPermissions(user, newPermissions, ResourceName.INSTALLATION);
        }).compose(_ -> roles.set(role.toBuilder().clearPermissions().addAllPermissions(names).build()))));
  }

  @Override
  public Future<Role> get(User user, String id) {
    return checkPermission(user, "roles.get").compose(_ -> getRole(id));
  }

  @Override
  public Future<List<Role>> list(User user) {
    return checkPermission(user, "roles.get").compose(_ -> roles.list());
  }

  @Override
  public Future<Void> delete(User user, String id) {
    return checkPermission(user, "roles.delete")
        .compose(_ -> withBindingLock(() -> getRole(id).compose(_ -> bindings.listByRole(id)).compose(
            roleBindings -> roleBindings.isEmpty()
                ? roles.delete(id)
                : Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, "Account '" + roleBindings.getFirst()
                    .getAccount() + "' still has the role '" + id + "'. Delete the bindings of the role first.")))));
  }

  private Future<Void> checkPermission(User user, String permission) {
    return permissions.checkPermissions(user, List.of(permission), ResourceName.INSTALLATION);
  }

  private Future<Void> withBindingLock(Supplier<Future<Void>> work) {
    return vertx.sharedData().withLocalLock(BindingService.LOCK, BindingService.LOCK_TIMEOUT_MILLIS, work);
  }

  private Future<Role> getRole(String id) {
    return roles.find(id).map(role -> role.orElseThrow(() -> new StatusException(GrpcStatus.NOT_FOUND, "Role '" + id
        + "' does not exist.")));
  }

  private void checkPermissionsExist(List<String> newPermissions) {
    Set<String> names = catalog.getPermissions();
    newPermissions.stream().filter(permission -> !names.contains(permission)).findFirst().ifPresent(permission -> {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Permission '" + permission + "' of a role does not exist. Save"
          + " the collections that have it first.");
    });
  }
}
