package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.GetRecordRequest;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * A reference to one record by its id. {@link RecordCollection#record(String)} returns it.
 *
 * <p>
 * The record itself is not loaded, and it might not exist. {@link #get()} reads it. The other methods change it or
 * {@linkplain #watch() watch} it without reading it first.
 *
 * @param <M> the type of the record: {@code JsonObject}, or a message from a proto file
 */
public class RecordReference<M> {

  private static final int MAX_ATTEMPTS = 5;

  final Backend backend;
  private final RecordCollection<M> collection;
  private final String id;
  private final M record;

  RecordReference(RecordCollection<M> collection, String id) {
    this.backend = collection.backend;
    this.collection = collection;
    this.id = Objects.requireNonNull(id, "id");
    this.record = collection.type.withValue(collection.type.createRecord(), "id", id);
  }

  /**
   * Returns the id of the record.
   *
   * @return the id
   */
  public String getId() {
    return id;
  }

  /**
   * Reads the record.
   *
   * @return a future that completes with the record. It fails with {@code NOT_FOUND} when the record does not exist or
   * does not match the filter of a rule for the action {@code VIEW}, and with {@code PERMISSION_DENIED} when the account
   * does not have the permission that the rules require
   */
  public Future<M> get() {
    return backend.send(RecordServiceGrpcClient.GetRecord, GetRecordRequest.newBuilder().setCollection(collection.type
        .getName()).setId(id).build()).map(response -> collection.type.unpack(response.getRecord()));
  }

  /**
   * Changes the record depending on its current values:
   *
   * <pre>{@code
   * alarms.record(id).update(alarm -> alarm.put("signal", alarm.getString("signal").toLowerCase()));
   * }</pre>
   *
   * <p>
   * This method reads the record, applies the function, and saves what the function returns. When someone else changes
   * the record at the same time, it starts again with the new values, up to five times in total. The function can
   * therefore run more than once, and it must not have side effects.
   *
   * @param change a function that returns the new record for the current one
   * @return a future that completes with the record as it was stored, or fails with {@code NOT_FOUND} when it does not
   * exist, or with {@code ABORTED} when all five attempts failed
   */
  public Future<M> update(UnaryOperator<M> change) {
    return update(change, 1);
  }

  /**
   * Updates single fields when the returned request is saved. The request sets the fields, and the others keep their
   * values:
   *
   * <pre>{@code
   * alarms.record(id).update().set("state", "acknowledged").save();
   * }</pre>
   *
   * @return the request, which completes with the record as it was stored. Saving fails with {@code NOT_FOUND} when the
   * record does not exist
   */
  public WriteRequest<M> update() {
    return collection.update(record, Set.of());
  }

  /**
   * Deletes the record, even when someone else has just changed it.
   *
   * @return a future that completes with {@code true} when the record was deleted, or {@code false} when it did not
   * exist
   */
  public Future<Boolean> delete() {
    return collection.delete(record);
  }

  /**
   * Returns a watch that reports the record and every change to it. The watch starts when it gets a handler.
   *
   * @return the watch
   */
  public Watch<M> watch() {
    return collection.query().where("id = {}", id).watch();
  }

  /**
   * Returns the roles and permissions on this record. This method makes no call.
   *
   * @return the access to the record
   */
  public Access access() {
    return new Access(backend, collection.type.getName(), id);
  }

  private Future<M> update(UnaryOperator<M> change, int attempt) {
    return get().compose(current -> collection.update(collection.type.withEtag(change.apply(current), current)).save())
        .recover(failure -> attempt < MAX_ATTEMPTS && failure instanceof BackendException exception && exception
            .getStatus() == GrpcStatus.ABORTED ? update(change, attempt + 1) : Future.failedFuture(failure));
  }
}
