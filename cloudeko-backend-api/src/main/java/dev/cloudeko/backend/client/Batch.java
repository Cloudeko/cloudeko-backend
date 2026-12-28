package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.DeleteRecords;
import dev.cloudeko.backend.api.v1.Write;
import io.vertx.core.Future;
import java.util.ArrayList;
import java.util.List;

/**
 * Several writes that the backend saves together. Either all of them are saved, or none. {@link Backend#batch()}
 * creates a batch, and {@link #send()} sends it:
 *
 * <pre>{@code
 * backend.batch()
 *     .require(projects.query().where("id = {} AND state = 'open'", project))
 *     .add(alarms.create(alarm))
 *     .add(projects.record(project).update().number("alarm_count").increment(1))
 *     .send();
 * }</pre>
 *
 * <p>
 * The writes can belong to different collections. The backend makes them in the order in which they were added. When
 * one of them fails, the batch fails with the same status and changes nothing.
 *
 * <p>
 * A batch has at most 1,000 writes. It can be sent once, and it must not be used by several threads at the same time.
 */
public class Batch {

  private final Backend backend;
  private final List<Write> writes = new ArrayList<>();
  private boolean isSent;

  Batch(Backend backend) {
    this.backend = backend;
  }

  /**
   * Adds a condition: the query must find at least one record. Otherwise the batch fails with
   * {@code FAILED_PRECONDITION}. No one else can change the records that the query finds until the batch is saved.
   *
   * @param query the query
   * @return this batch
   */
  public Batch require(RecordQuery<?> query) {
    writes.add(Write.newBuilder().setRequire(query.toQuery()).build());
    return this;
  }

  /**
   * Adds a create, an update, or an upsert.
   *
   * @param write the request, on which {@code save} was not called
   * @return this batch
   */
  public Batch add(WriteRequest<?> write) {
    writes.add(write.toWrite());
    return this;
  }

  /**
   * Adds the deletion of a record. The batch fails with {@code ABORTED} when the record has an {@code etag} and
   * {@linkplain RecordCollection##etags has changed}.
   *
   * @param collection the collection of the record
   * @param record the record, which needs at least an id
   * @param <M> the type of the record
   * @return this batch
   */
  public <M> Batch delete(RecordCollection<M> collection, M record) {
    writes.add(collection.toDeleteWrite(record));
    return this;
  }

  /**
   * Adds the deletion of every record that a query finds. The batch fails with {@code RESOURCE_EXHAUSTED} when these
   * are more than 10,000 records.
   *
   * @param query the query
   * @return this batch
   */
  public Batch delete(RecordQuery<?> query) {
    writes.add(Write.newBuilder().setDeleteRecords(DeleteRecords.newBuilder().setQuery(query.toQuery()).setReturnRecords(
        true)).build());
    return this;
  }

  /**
   * Sends this batch.
   *
   * @return a future that completes with the records that were written and deleted
   * @throws IllegalStateException when this batch was sent before
   */
  public Future<BatchResponse> send() {
    if (isSent) {
      throw new IllegalStateException("The batch was already sent.");
    }
    isSent = true;
    return writes.isEmpty()
        ? Future.succeededFuture(new BatchResponse(writes, List.of()))
        : backend.write(writes).map(responses -> new BatchResponse(writes, responses));
  }
}
