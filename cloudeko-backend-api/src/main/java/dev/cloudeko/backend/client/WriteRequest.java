package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.FieldTransform;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.client.impl.RecordValues;
import io.vertx.core.Future;
import java.util.function.Function;

/**
 * A write that has not been sent yet. The {@code create}, {@code update}, and {@code upsert} methods return it.
 *
 * <p>
 * A request first collects the values to write. {@link #save()} then sends it:
 *
 * <pre>{@code
 * alarms.record(id).update()
 *     .set("state", "acknowledged")
 *     .string("acknowledged_by").setSubject()
 *     .number("acknowledge_count").increment(1)
 *     .save();
 * }</pre>
 *
 * <p>
 * {@link Batch#add(WriteRequest)} sends it together with other writes. In that case, {@code save} must not be called.
 *
 * <h2>Values from the backend</h2>
 *
 * <p>
 * {@link #set(String, Object) set} writes a value that the program already has. Some values are better computed by the
 * backend, at the moment when it stores the record:
 *
 * <ul>
 * <li>{@link #number(String)} adds to a number. Two requests that add at the same time are both counted.
 * <li>{@link #string(String)} stores which account makes the call.
 * <li>{@link #time(String)} stores the current time of the backend, which is the same for every service.
 * </ul>
 *
 * <p>
 * A request can be sent once, and it must not be used by several threads at the same time.
 *
 * @param <T> what {@link #save()} returns: the stored record, or the number of records when a query is updated
 */
public class WriteRequest<T> {

  private final Backend backend;
  private final RecordValues<?> values;
  private final Function<RecordValues<?>, Write> message;
  private final Function<WriteResponse, T> reader;
  private boolean isSaved;

  WriteRequest(Backend backend, RecordValues<?> values, Function<RecordValues<?>, Write> message,
      Function<WriteResponse, T> reader) {
    this.backend = backend;
    this.values = values;
    this.message = message;
    this.reader = reader;
  }

  /**
   * Sets a field to a value.
   *
   * @param field the name of the field, such as {@code display_name}
   * @param value the value
   * @return this request
   * @throws IllegalArgumentException when the message has no such field, or when the value has the wrong type
   */
  public WriteRequest<T> set(String field, Object value) {
    values.set(field, value);
    return this;
  }

  /**
   * Clears a field, so that the record has no value for it.
   *
   * @param field the name of the field
   * @return this request
   * @throws IllegalArgumentException when the message has no such field
   */
  public WriteRequest<T> unset(String field) {
    values.unset(field);
    return this;
  }

  /**
   * Selects a number field to add to or to subtract from. Only an update supports this.
   *
   * @param field the name of the field
   * @return the operations for a number
   * @throws IllegalArgumentException when the message has no such field, or when it is not a number
   */
  public NumberTransform<T> number(String field) {
    values.getType().checkNumber(field);
    return new NumberTransform<>(this, values.getType(), field);
  }

  /**
   * Selects a string field to store which account makes the call.
   *
   * @param field the name of the field
   * @return the operations for a string
   * @throws IllegalArgumentException when the message has no such field, or when it is not a string
   */
  public StringTransform<T> string(String field) {
    values.getType().checkString(field);
    return new StringTransform<>(this, field);
  }

  /**
   * Selects a time field to set from the clock of the backend.
   *
   * @param field the name of the field
   * @return the operations for a time
   * @throws IllegalArgumentException when the message has no such field, or when it is not a time
   */
  public TimeTransform<T> time(String field) {
    values.getType().checkTime(field);
    return new TimeTransform<>(this, field);
  }

  /**
   * Sends this request.
   *
   * @return a future that completes with the stored record, or with the number of records when a query is updated
   * @throws IllegalStateException when this request was sent before, or when an update sets no field
   */
  public Future<T> save() {
    return backend.write(toWrite()).map(reader);
  }

  WriteRequest<T> transform(FieldTransform transform) {
    values.transform(transform);
    return this;
  }

  Write toWrite() {
    if (isSaved) {
      throw new IllegalStateException("The write was already saved.");
    }
    Write write = message.apply(values);
    isSaved = true;
    return write;
  }
}
