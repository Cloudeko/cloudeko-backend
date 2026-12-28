package dev.cloudeko.backend.permission.impl;

import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.access.internal.IamServer;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.access.internal.RoleClient;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.Role;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.permission.internal.BindingService;
import dev.cloudeko.backend.permission.internal.PermissionService;
import dev.cloudeko.data.Database;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.InstantSource;
import java.util.List;

public class BindingServiceImpl implements BindingService {

  private final Vertx vertx;
  private final RoleClient roles;
  private final BindingClient bindings;
  private final PermissionService permissions;
  private final AccountService accounts;
  private final CollectionCatalog catalog;
  private final Database database;
  private final InstantSource clock;

  public BindingServiceImpl(Vertx vertx, IamServer iam, PermissionService permissions, AccountService accounts,
      CollectionCatalog catalog, Database database, InstantSource clock) {
    this.vertx = vertx;
    this.roles = iam.getRoleClient();
    this.bindings = iam.getBindingClient();
    this.permissions = permissions;
    this.accounts = accounts;
    this.catalog = catalog;
    this.database = database;
    this.clock = clock;
  }

  @Override
  public Future<Void> create(User user, Binding binding) {
    ResourceName resource = toResourceName(binding);
    if (binding.getRole().isEmpty() || binding.getAccount().isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Fields 'role' and 'account' of a binding are required.");
    }
    return permissions.checkPermissions(user, List.of("bindings.create"), resource).compose(_ -> vertx.sharedData()
        .withLocalLock(LOCK, LOCK_TIMEOUT_MILLIS, () -> checkRecord(resource)
            .compose(_ -> checkAccount(binding.getAccount()))
            .compose(_ -> getRole(binding.getRole()))
            .compose(role -> permissions.checkPermissions(user, role.getPermissionsList(), resource))
            .compose(_ -> bindings.create(binding))));
  }

  @Override
  public Future<Void> delete(User user, Binding binding) {
    ResourceName resource = new ResourceName(binding.getResourceType(), binding.getResourceId());
    return permissions.checkPermissions(user, List.of("bindings.delete"), resource).compose(_ -> vertx.sharedData()
        .withLocalLock(LOCK, LOCK_TIMEOUT_MILLIS, () -> bindings.find(resource, binding.getRole(), binding.getAccount())
            .map(entry -> entry.orElseThrow(() -> new StatusException(GrpcStatus.NOT_FOUND, "Account '" + binding
                .getAccount() + "' does not have the role '" + binding.getRole() + "' on '" + resource + "'.")))
            .compose(entry -> bindings.delete(List.of(entry)))));
  }

  @Override
  public Future<List<Binding>> listByResource(User user, ResourceName resource) {
    return permissions.checkPermissions(user, List.of("bindings.get"), resource).compose(_ -> bindings.listByResource(
        resource));
  }

  @Override
  public Future<List<Binding>> listByRole(User user, String role) {
    return permissions.checkPermissions(user, List.of("bindings.get"), ResourceName.INSTALLATION).compose(
        _ -> bindings.listByRole(role));
  }

  @Override
  public Future<List<Binding>> listByAccount(User user, String account) {
    return permissions.checkPermissions(user, List.of("bindings.get"), ResourceName.INSTALLATION).compose(
        _ -> bindings.listByAccount(account));
  }

  private ResourceName toResourceName(Binding binding) {
    ResourceName resource = new ResourceName(binding.getResourceType(), binding.getResourceId());
    if (resource.collection().isEmpty() != resource.id().isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Fields 'resource_type' and 'resource_id' of a"
          + " binding must either both be set or both be empty.");
    }
    if (!resource.equals(ResourceName.INSTALLATION) && catalog.findCollection(resource.collection()).filter(
        Collection::isResource).isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'resource_type' of a binding is '" + resource
          .collection() + "', but no rule checks permissions on records of this collection.");
    }
    return resource;
  }

  private Future<Void> checkRecord(ResourceName resource) {
    if (resource.equals(ResourceName.INSTALLATION)) {
      return Future.succeededFuture();
    }
    return new RecordBackend(catalog.getCollection(resource.collection()), database).findUnexpired(resource.id(), clock
        .instant()).compose(
            record -> record.isPresent()
                ? Future.succeededFuture()
                : Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, "Record '" + resource.id() + "' of '"
                    + resource.collection() + "' does not exist, so no role can be granted on it.")));
  }

  private Future<Void> checkAccount(String id) {
    return accounts.find(id).compose(account -> account.isPresent()
        ? Future.succeededFuture()
        : Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, "Account '" + id
            + "' does not exist, so it cannot get a role.")));
  }

  private Future<Role> getRole(String id) {
    return roles.find(id).map(role -> role.orElseThrow(() -> new StatusException(GrpcStatus.FAILED_PRECONDITION,
        "Role '" + id + "' does not exist, so it cannot be granted.")));
  }
}
