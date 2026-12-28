package dev.cloudeko.backend.client;

/**
 * A change that a {@link Watch} reports.
 *
 * <ul>
 * <li>{@link Added}: a record matches the query, either since the start of the watch or after a write
 * <li>{@link Changed}: a record has new values and still matches the query
 * <li>{@link Removed}: a record was deleted, does not match the query anymore, or can no longer be read by the account.
 * Only its id is known
 * </ul>
 *
 * @param <M> the type of the record
 */
public sealed interface RecordChange<M> {

  record Added<M>(M record) implements RecordChange<M> {
  }

  record Changed<M>(M record) implements RecordChange<M> {
  }

  record Removed<M>(String id) implements RecordChange<M> {
  }
}
