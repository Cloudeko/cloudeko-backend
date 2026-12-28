package dev.cloudeko.backend.migration.internal;

import io.vertx.core.Future;
import java.util.List;

public interface CollectionService {

  /**
   * Loads the collections that the services have saved. This happens before the backend accepts calls.
   */
  Future<Void> start();

  /**
   * Creates collections of a service, or changes the existing ones with the same names. Other collections of the
   * service do not change. It fails with {@code FAILED_PRECONDITION} when the existing records do not fit the new
   * fields.
   *
   * <p>
   * A removed field is deleted with its values. When a change means that roles can no longer be granted on the
   * records of a collection, the bindings on these records are deleted.
   */
  Future<Void> save(String service, List<dev.cloudeko.backend.api.v1.Collection> collections);

  /**
   * Deletes a collection with its records. It fails with {@code NOT_FOUND} when the service does not have the
   * collection, and with {@code FAILED_PRECONDITION} when another collection refers to it.
   */
  Future<Void> delete(String service, String name);

  /**
   * Returns a collection as its service has saved it. It throws a {@code StatusException} with {@code NOT_FOUND} when
   * the collection does not exist.
   */
  dev.cloudeko.backend.api.v1.Collection get(String name);

  /**
   * Lists the collections of all services, sorted by name.
   */
  List<dev.cloudeko.backend.api.v1.Collection> list();
}
