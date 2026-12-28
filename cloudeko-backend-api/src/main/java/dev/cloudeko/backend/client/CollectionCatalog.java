package dev.cloudeko.backend.client;

import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.CollectionServiceGrpcClient;
import dev.cloudeko.backend.api.v1.ListCollectionsRequest;
import dev.cloudeko.backend.api.v1.SaveCollectionsRequest;
import io.vertx.core.Future;
import java.util.List;
import java.util.stream.Stream;

/**
 * The collections of the installation. {@link ServiceBackend#collections()} returns them.
 *
 * <p>
 * A service defines its own collections and saves them when it starts. The backend creates a table for each new
 * collection. When a definition has changed, the backend changes the table and keeps the records:
 *
 * <pre>{@code
 * backend.collections().save(
 *     new Collection("projects")
 *         .addField(new TextField("name").setRequired(true).setMax(200)),
 *     new Collection("alarms")
 *         .addField(new TextField("signal").setRequired(true).setMax(200))
 *         .addField(new RelationField("project", "projects").setCascadeDelete(true)));
 * }</pre>
 *
 * <p>
 * A service can read the definitions of every collection, but it can change and delete only its own.
 *
 * @see Collection
 * @see MessageCollection
 */
public class CollectionCatalog {

  private final ServiceBackend backend;

  CollectionCatalog(ServiceBackend backend) {
    this.backend = backend;
  }

  /**
   * Creates collections, or changes the existing ones with the same names. Collections that are not passed stay as they
   * are. A definition that has not changed has no effect, so a service can call this method at every start.
   *
   * <p>
   * When a definition no longer has a field, the backend deletes this field with all of its values. This also applies
   * when an older version of the service saves its definition again.
   *
   * <p>
   * The call changes nothing when it fails:
   *
   * <ul>
   * <li>{@code INVALID_ARGUMENT} when a definition is not valid, for example because a rule names a field that does not
   * exist
   * <li>{@code FAILED_PRECONDITION} when a collection belongs to another service, when existing records do not fit the
   * new definition, or when a field would change to another type, for example from a text to a number
   * </ul>
   *
   * @param collections the collections, which can refer to each other
   * @return a future that completes when the collections are ready to use
   */
  public Future<Void> save(CollectionDefinition... collections) {
    return backend.send(CollectionServiceGrpcClient.SaveCollections, SaveCollectionsRequest.newBuilder()
        .addAllCollections(Stream.of(collections).map(CollectionDefinition::toProtobuf).toList())
        .build()).mapEmpty();
  }

  /**
   * Creates or changes collections whose records are messages from a proto file. The options of each message define its
   * rules and its table. In every other way, this is the same as {@link #save(CollectionDefinition...)}.
   *
   * @param prototypes the default instances of the messages, such as {@code Alarm.getDefaultInstance()}
   * @return a future that completes when the collections are ready to use
   */
  public Future<Void> save(Message... prototypes) {
    return save(Stream.of(prototypes).map(MessageCollection::new).toArray(CollectionDefinition[]::new));
  }

  /**
   * Returns a reference to one collection, to read its definition or to delete it. This method makes no call.
   *
   * @param name the name of the collection
   * @return the reference
   */
  public CollectionReference collection(String name) {
    return new CollectionReference(backend, this, name);
  }

  /**
   * Lists the collections of every service.
   *
   * @return a future that completes with the definitions, sorted by name
   */
  public Future<List<CollectionDefinition>> list() {
    return backend.send(CollectionServiceGrpcClient.ListCollections, ListCollectionsRequest.getDefaultInstance()).map(
        response -> response.getCollectionsList().stream().map(this::toDefinition).toList());
  }

  CollectionDefinition toDefinition(dev.cloudeko.backend.api.v1.Collection collection) {
    return collection.hasFields() ? new Collection(collection) : new MessageCollection(collection);
  }
}
