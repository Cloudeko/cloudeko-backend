package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccessServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.ListBindingsRequest;
import dev.cloudeko.backend.api.v1.ListBindingsResponse;
import io.vertx.core.Future;
import java.util.List;

/**
 * The bindings of a record, of a role, or of an account. A <i>binding</i> records that an account has a role, either on
 * one record or on the whole installation.
 *
 * <p>
 * Three methods return bindings:
 *
 * <ul>
 * <li>{@link Access#bindings()} returns the ones on a record, which show who has a role there.
 * <li>{@link RoleReference#bindings()} returns the ones of a role, which show who has it.
 * <li>{@link AccountReference#bindings()} returns the ones of an account, which show what it has.
 * </ul>
 *
 * @see Access#binding(String, String)
 */
public class BindingCollection {

  private final Backend backend;
  private final ListBindingsRequest request;

  BindingCollection(Backend backend, ListBindingsRequest request) {
    this.backend = backend;
    this.request = request;
  }

  /**
   * Lists the bindings. An account needs the permission {@code bindings.get}. For the bindings of a record, it needs it
   * on this record, and otherwise on the installation.
   *
   * @return a future that completes with the bindings
   */
  public Future<List<Binding>> list() {
    return backend.send(AccessServiceGrpcClient.ListBindings, request).map(ListBindingsResponse::getBindingsList);
  }
}
