package dev.cloudeko.backend.permission.internal;

import dev.cloudeko.backend.api.v1.Role;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import java.util.List;

/**
 * Manages the roles. Each method checks that the user has the permission for it on the installation, such as
 * {@code roles.update}, and fails with {@code PERMISSION_DENIED} otherwise.
 */
public interface RoleService {

  /**
   * Creates a role, or replaces the permissions of an existing one. The user must have every permission that this
   * adds to the role. It fails with {@code INVALID_ARGUMENT} when an added permission does not exist.
   */
  Future<Void> set(User user, Role role);

  /**
   * Returns a role by its id. It fails with {@code NOT_FOUND} when the role does not exist.
   */
  Future<Role> get(User user, String id);

  /**
   * Lists all roles, sorted by id.
   */
  Future<List<Role>> list(User user);

  /**
   * Deletes a role. It fails with {@code FAILED_PRECONDITION} when an account still has the role.
   */
  Future<Void> delete(User user, String id);
}
