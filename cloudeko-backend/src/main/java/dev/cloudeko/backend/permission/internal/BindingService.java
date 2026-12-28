package dev.cloudeko.backend.permission.internal;

import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.Binding;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import java.util.List;

/**
 * Manages the bindings, which give accounts their roles. Each method checks that the user has the permission for it,
 * such as {@code bindings.create}, and fails with {@code PERMISSION_DENIED} otherwise.
 */
public interface BindingService {

  /**
   * The name of the local lock for everything that must not run at the same time as a change of the bindings: other
   * changes of roles and bindings, and the creation and cleanup of the records and accounts that they refer to.
   */
  String LOCK = "cloudeko-backend.bindings";

  long LOCK_TIMEOUT_MILLIS = 60_000;

  /**
   * Creates a binding. The user must have every permission of the role on the same resource. It fails with
   * {@code FAILED_PRECONDITION} when the role, the account, or the record does not exist.
   */
  Future<Void> create(User user, Binding binding);

  /**
   * Deletes a binding. It fails with {@code NOT_FOUND} when the account does not have the role on the resource.
   */
  Future<Void> delete(User user, Binding binding);

  /**
   * Lists the bindings on a resource. It does not list the ones on its parents.
   */
  Future<List<Binding>> listByResource(User user, ResourceName resource);

  /**
   * Lists the bindings to a role on all resources. The user must have the permission on the installation.
   */
  Future<List<Binding>> listByRole(User user, String role);

  /**
   * Lists the bindings of an account on all resources. The user must have the permission on the installation.
   */
  Future<List<Binding>> listByAccount(User user, String account);
}
