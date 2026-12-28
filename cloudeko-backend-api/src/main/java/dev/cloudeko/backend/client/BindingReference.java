package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccessServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.CreateBindingRequest;
import dev.cloudeko.backend.api.v1.DeleteBindingRequest;
import io.vertx.core.Future;

/**
 * A reference to one binding, which grants a role to an account. {@link Access#binding(String, String)} returns it.
 */
public class BindingReference {

  private final Backend backend;
  private final Binding binding;

  BindingReference(Backend backend, Binding binding) {
    this.backend = backend;
    this.binding = binding;
  }

  /**
   * Grants the role to the account. When the account already has the role here, this has no effect.
   *
   * <p>
   * An account needs the permission {@code bindings.create} here. It can only grant a role if it has all permissions of
   * that role here itself. Otherwise the call fails with {@code PERMISSION_DENIED}. A service can grant every role.
   *
   * @return a future that completes when the account has the role. It fails with {@code INVALID_ARGUMENT} when roles
   * cannot be granted on records of this collection, and with {@code FAILED_PRECONDITION} when the role, the account, or
   * the record does not exist
   */
  public Future<Void> create() {
    return backend.send(AccessServiceGrpcClient.CreateBinding, CreateBindingRequest.newBuilder().setBinding(binding)
        .build()).mapEmpty();
  }

  /**
   * Takes the role away from the account. When the account also has the same role somewhere above, such as on the
   * installation, it keeps its permissions.
   *
   * <p>
   * An account needs the permission {@code bindings.delete} here.
   *
   * @return a future that completes with {@code true} when the binding was deleted, or {@code false} when the account
   * does not have the role here
   */
  public Future<Boolean> delete() {
    return backend.delete(AccessServiceGrpcClient.DeleteBinding, DeleteBindingRequest.newBuilder().setBinding(binding)
        .build());
  }
}
