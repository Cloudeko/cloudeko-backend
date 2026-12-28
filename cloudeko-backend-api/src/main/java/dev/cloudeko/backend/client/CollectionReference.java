package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.CollectionServiceGrpcClient;
import dev.cloudeko.backend.api.v1.DeleteCollectionRequest;
import dev.cloudeko.backend.api.v1.GetCollectionRequest;
import io.vertx.core.Future;
import java.util.Objects;

public class CollectionReference {

  private final ServiceBackend backend;
  private final CollectionCatalog catalog;
  private final String name;

  CollectionReference(ServiceBackend backend, CollectionCatalog catalog, String name) {
    this.backend = backend;
    this.catalog = catalog;
    this.name = Objects.requireNonNull(name, "name");
  }

  /**
   * Returns the name of the collection.
   *
   * @return the name
   */
  public String getName() {
    return name;
  }

  /**
   * Reads the definition of the collection.
   *
   * @return a future that completes with a {@link Collection} or a {@link MessageCollection}, or fails with
   * {@code NOT_FOUND} when the collection does not exist
   */
  public Future<CollectionDefinition> get() {
    return backend.send(CollectionServiceGrpcClient.GetCollection, GetCollectionRequest.newBuilder().setName(name)
        .build()).map(catalog::toDefinition);
  }

  /**
   * Deletes the collection with all of its records.
   *
   * @return a future that completes with {@code true} when the collection was deleted, or {@code false} when this
   * service has no such collection. It fails with {@code FAILED_PRECONDITION} when another collection refers to it
   */
  public Future<Boolean> delete() {
    return backend.delete(CollectionServiceGrpcClient.DeleteCollection, DeleteCollectionRequest.newBuilder().setName(
        name).build());
  }
}
