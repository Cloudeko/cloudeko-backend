package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.CheckPermissionsRequest;
import dev.cloudeko.backend.api.v1.ListBindingsRequest;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import io.vertx.core.Future;

/**
 * The roles and permissions on one record, or on the whole installation.
 *
 * <p>
 * {@link RecordReference#access()} returns the access to one record, and {@link Backend#access()} returns the access to
 * the installation.
 *
 * <p>
 * A <i>permission</i> is a name for something that an account can do, such as {@code alarms.update}. A <i>role</i> is a
 * set of permissions. An account gets the permissions by getting a role:
 *
 * <pre>{@code
 * backend.collection("projects").record("ledger").access().binding("operator", account).create();
 * }</pre>
 *
 * <p>
 * The account now has the permissions of the role {@code operator} on the project {@code ledger}, and on everything
 * that belongs to this project, such as its alarms. A role that is granted on the installation applies to every record.
 *
 * <p>
 * A role can only be granted on a record when a {@link Rule} checks a permission on records of its collection. For
 * example, {@code setPermission("alarms.get", "project")} makes this possible for projects, but not for single alarms.
 *
 * @see Collection
 * @see RoleReference
 */
public class Access {

  private final Backend backend;
  private final String collection;
  private final String id;

  Access(Backend backend, String collection, String id) {
    this.backend = backend;
    this.collection = collection;
    this.id = id;
  }

  /**
   * Checks whether the account has a permission here.
   *
   * <p>
   * The backend checks the rules of a collection by itself. This method is for actions that are not calls to the backend,
   * such as an export. {@link Collection#addPermission(String)} declares a permission for such an action.
   *
   * @param permission the permission, such as {@code alarms.export}
   * @return a future that completes with {@code true} when the account has the permission. It is always {@code true}
   * for a service. The future fails with {@code INVALID_ARGUMENT} when no collection declares the permission
   */
  public Future<Boolean> hasPermission(String permission) {
    return backend.send(RecordServiceGrpcClient.CheckPermissions, CheckPermissionsRequest.newBuilder().setCollection(
        collection).setId(id).addPermissions(permission).build()).map(response -> response.getPermissionsList().contains(
            permission));
  }

  /**
   * Returns the permissions that the account has here. This method makes no call.
   *
   * @return the permissions
   */
  public PermissionCollection permissions() {
    return new PermissionCollection(backend, CheckPermissionsRequest.newBuilder().setCollection(collection).setId(id)
        .build());
  }

  /**
   * Returns a reference to the binding that grants a role to an account here. This method makes no call, so the binding
   * does not have to exist yet.
   *
   * @param role the id of the role
   * @param account the id of the account
   * @return the reference
   */
  public BindingReference binding(String role, String account) {
    return new BindingReference(backend, Binding.newBuilder().setRole(role).setAccount(account).setResourceType(collection)
        .setResourceId(id).build());
  }

  /**
   * Returns the bindings here, which show who has a role on this record. They do not include roles that are granted
   * somewhere above. This method makes no call.
   *
   * @return the bindings
   */
  public BindingCollection bindings() {
    return new BindingCollection(backend, ListBindingsRequest.newBuilder().setResource(ListBindingsRequest.Resource
        .newBuilder().setType(collection).setId(id)).build());
  }
}
