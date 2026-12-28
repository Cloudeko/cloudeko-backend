package dev.cloudeko.backend.access.internal;

import dev.cloudeko.backend.api.v1.Role;
import io.vertx.core.Future;
import java.util.List;
import java.util.Optional;

public interface RoleClient {
  /**
   * Creates a role, or replaces the permissions of an existing one. It fails with {@code INVALID_ARGUMENT} when the
   * id has characters that are not allowed.
   */
  Future<Void> set(Role role);

  /**
   * Finds a role by its id.
   */
  Future<Optional<Role>> find(String id);

  /**
   * Lists all roles, sorted by id.
   */
  Future<List<Role>> list();

  /**
   * Deletes a role. It does not delete the bindings to the role. This has no effect when the role does not exist.
   */
  Future<Void> delete(String id);
}
