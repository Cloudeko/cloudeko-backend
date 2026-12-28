package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccessServiceGrpcClient;
import dev.cloudeko.backend.api.v1.DeleteRoleRequest;
import dev.cloudeko.backend.api.v1.GetRoleRequest;
import dev.cloudeko.backend.api.v1.ListBindingsRequest;
import dev.cloudeko.backend.api.v1.Role;
import dev.cloudeko.backend.api.v1.SetRoleRequest;
import io.vertx.core.Future;
import java.util.List;
import java.util.Objects;

/**
 * A reference to one role by its id. {@link Backend#role(String)} returns it.
 *
 * <p>
 * A role is a named set of permissions. The following example creates the role {@code operator}, and gives it to an
 * account on one project:
 *
 * <pre>{@code
 * backend.role("operator").setPermissions("alarms.get", "alarms.update")
 *     .compose(_ -> backend.collection("projects").record("ledger").access().binding("operator", account).create());
 * }</pre>
 *
 * <p>
 * The backend checks a role each time an account uses it, so a change of its permissions applies to every account that
 * has the role.
 */
public class RoleReference {

  private final Backend backend;
  private final String id;

  RoleReference(Backend backend, String id) {
    this.backend = backend;
    this.id = Objects.requireNonNull(id, "id");
  }

  /**
   * Returns the id of the role.
   *
   * @return the id
   */
  public String getId() {
    return id;
  }

  /**
   * Reads the role. An account needs the permission {@code roles.get} on the installation.
   *
   * @return a future that completes with the role, or fails with {@code NOT_FOUND} when it does not exist
   */
  public Future<Role> get() {
    return backend.send(AccessServiceGrpcClient.GetRole, GetRoleRequest.newBuilder().setId(id).build());
  }

  /**
   * Replaces the permissions of the role. When the role does not exist yet, this creates it.
   *
   * <p>
   * An account needs the permission {@code roles.update} on the installation. It can only add permissions that it has
   * there itself.
   *
   * @param permissions all permissions of the role, such as {@code alarms.update}. It can have at most 500
   * @return a future that completes when the role is stored. It fails with {@code INVALID_ARGUMENT} when no collection
   * has one of the added permissions
   */
  public Future<Void> setPermissions(String... permissions) {
    return backend.send(AccessServiceGrpcClient.SetRole, SetRoleRequest.newBuilder().setRole(Role.newBuilder().setId(id)
        .addAllPermissions(List.of(permissions))).build()).mapEmpty();
  }

  /**
   * Deletes the role. An account needs the permission {@code roles.delete} on the installation.
   *
   * @return a future that completes with {@code true} when the role was deleted, or {@code false} when it does not
   * exist. It fails with {@code FAILED_PRECONDITION} when an account still has the role
   */
  public Future<Boolean> delete() {
    return backend.delete(AccessServiceGrpcClient.DeleteRole, DeleteRoleRequest.newBuilder().setId(id).build());
  }

  /**
   * Returns the bindings of the role, which show who has it, and where. This method makes no call.
   *
   * @return the bindings
   */
  public BindingCollection bindings() {
    return new BindingCollection(backend, ListBindingsRequest.newBuilder().setRole(id).build());
  }
}
