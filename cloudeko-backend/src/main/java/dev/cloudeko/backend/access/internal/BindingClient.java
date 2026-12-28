package dev.cloudeko.backend.access.internal;

import dev.cloudeko.backend.api.v1.Binding;
import io.vertx.core.Future;
import java.util.List;
import java.util.Optional;

public interface BindingClient {
  /**
   * Creates a binding. This has no effect when the account already has the role on this record.
   */
  Future<Void> create(Binding binding);

  /**
   * Finds the binding of an account to a role on a resource. It does not search the parents of the resource.
   */
  Future<Optional<Binding>> find(ResourceName resource, String role, String account);

  /**
   * Deletes bindings. This has no effect for a binding that does not exist.
   */
  Future<Void> delete(List<Binding> bindings);

  /**
   * Lists the bindings on a resource. It does not list the ones on its parents.
   */
  Future<List<Binding>> listByResource(ResourceName resource);

  /**
   * Lists the bindings on all records of a collection. This reads every binding in OpenFGA, so use it only when a
   * collection changes.
   */
  Future<List<Binding>> listByCollection(String collection);

  /**
   * Lists the bindings to a role on all resources.
   */
  Future<List<Binding>> listByRole(String role);

  /**
   * Lists the bindings of an account on all resources.
   */
  Future<List<Binding>> listByAccount(String account);
}
