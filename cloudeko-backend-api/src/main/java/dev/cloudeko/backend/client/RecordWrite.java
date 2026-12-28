package dev.cloudeko.backend.client;

/**
 * What a write did to a record, as part of a {@link TriggerEvent}.
 *
 * <ul>
 * <li>{@link Created} has the new record.
 * <li>{@link Updated} has the record before and after the write.
 * <li>{@link Deleted} has the record as it was before. A record that expires is also reported in this way.
 * </ul>
 *
 * @param <M> the type of the record
 */
public sealed interface RecordWrite<M> {

  record Created<M>(M record) implements RecordWrite<M> {
  }

  record Updated<M>(M before, M record) implements RecordWrite<M> {
  }

  record Deleted<M>(M record) implements RecordWrite<M> {
  }
}
