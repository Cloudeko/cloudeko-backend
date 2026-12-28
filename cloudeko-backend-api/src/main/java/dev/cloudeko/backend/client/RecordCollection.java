package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.CreateRecord;
import dev.cloudeko.backend.api.v1.DeleteRecord;
import dev.cloudeko.backend.api.v1.UpdateRecord;
import dev.cloudeko.backend.api.v1.UpsertRecord;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.client.impl.RecordType;
import dev.cloudeko.backend.client.impl.RecordValues;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * The records of one collection.
 *
 * <p>
 * {@link Backend#collection(String)} returns a {@code RecordCollection} for records that are JSON objects, and
 * {@link Backend#collection(Message)} returns one for records that are messages from a proto file. Both work in the
 * same way:
 *
 * <pre>{@code
 * RecordCollection<JsonObject> alarms = backend.collection("alarms");
 *
 * alarms.create(new JsonObject().put("signal", "pump-3").put("project", "ledger")).save()
 *     .compose(alarm -> alarms.record(alarm.getString("id")).update().set("state", "acknowledged").save())
 *     .onSuccess(alarm -> System.out.println("The new etag is " + alarm.getString("etag")));
 * }</pre>
 *
 * <p>
 * This class reads and writes records. To change the fields or the rules of the collection, use
 * {@link ServiceBackend#collections()}.
 *
 * <h2><a id="etags">Concurrent changes</a></h2>
 *
 * <p>
 * Every record has an {@code etag}, which changes with each write. When a record that was read earlier is passed to
 * {@link #update(Object, String...) update} or {@link #delete(Object) delete}, the backend compares the {@code etag} of
 * the record with the stored one. If they differ, someone else has changed the record in the meantime. The write then
 * fails with {@code ABORTED}, so that it does not overwrite their change. The solution is to read the record again and
 * to repeat the change, which {@link RecordReference#update(UnaryOperator)} does.
 *
 * <p>
 * A record that has no {@code etag} is written without this check.
 *
 * @param <M> the type of the records: {@link JsonObject}, or a message from a proto file
 * @see RecordQuery
 * @see RecordReference
 */
public class RecordCollection<M> {

  private static final Set<String> EVERY_FIELD = Set.of("*");

  final Backend backend;
  final RecordType<M> type;

  RecordCollection(Backend backend, RecordType<M> type) {
    this.backend = backend;
    this.type = type;
  }

  /**
   * Returns a reference to one record. This method makes no call, so it does not check that the record exists.
   *
   * @param id the id of the record
   * @return the reference
   */
  public RecordReference<M> record(String id) {
    return new RecordReference<>(this, id);
  }

  /**
   * Returns a query that finds every record of the collection. Its {@code where} methods narrow it down.
   *
   * @return the query
   */
  public RecordQuery<M> query() {
    return new RecordQuery<>(backend, type, "", "");
  }

  /**
   * Creates a record when the returned request is saved. The backend generates an id when the record has none.
   *
   * <p>
   * Saving fails with {@code ALREADY_EXISTS} when another record has the same id, or the same values in a unique index.
   *
   * @param record the new record
   * @return the request, which completes with the record as it was stored, including its id and {@code etag}
   */
  public WriteRequest<M> create(M record) {
    return create(record, "", false);
  }

  /**
   * Creates a record when the returned request is saved, unless another record has the same id or the same values in a
   * unique index. The existing record then stays as it is, and saving does not fail.
   *
   * @param record the new record
   * @return the request, which completes with the record as it was stored, or with {@code null} when there was one
   * already
   */
  public WriteRequest<M> createIfAbsent(M record) {
    return create(record, "", true);
  }

  /**
   * Updates a record when the returned request is saved. The id of the record says which one.
   *
   * <p>
   * Without {@code fields}, the record replaces the stored one, and a field that has no value is cleared. With
   * {@code fields}, only these fields are written. Saving fails with {@code NOT_FOUND} when the record does not exist,
   * and with {@code ABORTED} when it {@linkplain ##etags has changed}.
   *
   * @param record the record with its new values
   * @param fields the names of the fields to write, or none to write all of them
   * @return the request, which completes with the record as it was stored
   * @throws IllegalArgumentException when the message has no such field
   */
  public WriteRequest<M> update(M record, String... fields) {
    List.of(fields).forEach(type::checkField);
    return update(record, fields.length == 0 ? EVERY_FIELD : Set.of(fields));
  }

  /**
   * Updates a record if it exists, and creates it otherwise, when the returned request is saved. An account needs the
   * permission to do both.
   *
   * @param record the record
   * @param uniqueFields the names of the fields that identify the record, which must have a unique index, or none to
   * identify it by its id
   * @return the request, which completes with the record as it was stored
   * @throws IllegalArgumentException when the message has no such field
   */
  public WriteRequest<M> upsert(M record, String... uniqueFields) {
    List.of(uniqueFields).forEach(type::checkField);
    return write(record, EVERY_FIELD, values -> Write.newBuilder().setUpsert(UpsertRecord.newBuilder().setRecord(values
        .toAny()).addAllUniqueFields(List.of(uniqueFields)).addAllTransforms(values.getTransforms())).build());
  }

  /**
   * Deletes a record. The call fails with {@code ABORTED} when the record {@linkplain ##etags has changed}.
   *
   * @param record the record, which needs at least an id
   * @return a future that completes with {@code true} when the record was deleted, or {@code false} when it did not
   * exist
   */
  public Future<Boolean> delete(M record) {
    return backend.write(toDeleteWrite(record)).map(response -> response.getCount() > 0);
  }

  Write toDeleteWrite(M record) {
    return Write.newBuilder().setDelete(DeleteRecord.newBuilder().setCollection(type.getName()).setId(type.getId(record))
        .setEtag(type.getEtag(record))).build();
  }

  WriteRequest<M> create(M record, String password, boolean isIfAbsent) {
    return write(record, EVERY_FIELD, values -> Write.newBuilder().setCreate(CreateRecord.newBuilder().setRecord(values
        .toAny()).setPassword(password).setIfAbsent(isIfAbsent).addAllTransforms(values.getTransforms())).build());
  }

  WriteRequest<M> update(M record, Set<String> fields) {
    return write(record, fields, values -> Write.newBuilder().setUpdate(UpdateRecord.newBuilder().setRecord(values
        .toAny()).setFields(values.toFieldMask()).addAllTransforms(values.getTransforms())).build());
  }

  private WriteRequest<M> write(M record, Set<String> fields, Function<RecordValues<?>, Write> message) {
    return new WriteRequest<>(backend, new RecordValues<>(type, record, fields), message,
        response -> response.getRecordsCount() == 0 ? null : type.unpack(response.getRecords(0)));
  }
}
