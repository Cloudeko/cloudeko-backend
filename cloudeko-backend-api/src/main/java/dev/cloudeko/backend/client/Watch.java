package dev.cloudeko.backend.client;

import com.google.protobuf.Any;
import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import dev.cloudeko.backend.api.v1.WatchRecordsRequest;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse;
import dev.cloudeko.backend.client.RecordChange.Added;
import dev.cloudeko.backend.client.RecordChange.Changed;
import dev.cloudeko.backend.client.RecordChange.Removed;
import dev.cloudeko.backend.client.impl.RecordType;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A stream of the records that match a query, and of every change to them. {@link RecordQuery#watch()} and
 * {@link RecordReference#watch()} return it.
 *
 * <p>
 * A watch starts when it gets a handler. It first reports every record that matches as {@link RecordChange.Added}.
 * After that, it reports changes when they happen:
 *
 * <pre>{@code
 * Watch<JsonObject> watch = alarms.query().where("project = {}", project).watch();
 *
 * watch.exceptionHandler(failure -> System.err.println("The watch has ended: " + failure.getMessage()));
 * watch.handler(change -> {
 *   switch (change) {
 *     case RecordChange.Added(JsonObject alarm) -> alarmsById.put(alarm.getString("id"), alarm);
 *     case RecordChange.Changed(JsonObject alarm) -> alarmsById.put(alarm.getString("id"), alarm);
 *     case RecordChange.Removed(String id) -> alarmsById.remove(id);
 *   }
 * });
 * }</pre>
 *
 * <p>
 * A watch reports the latest state, not every write. When a record changes several times while the handler is busy or
 * the connection is lost, the watch reports one change with the last values. To process every write, use a
 * {@link Trigger}.
 *
 * <h2>End of a watch</h2>
 *
 * <p>
 * When the connection is lost, the watch connects again and reports what has changed in the meantime. It ends only when
 * {@link #close()} is called or when it fails. In that case, the exception handler gets one of these failures:
 *
 * <ul>
 * <li>{@code UNAUTHENTICATED} when the session of the account has ended, or when the watch has to connect again and its
 * token has expired
 * <li>{@code RESOURCE_EXHAUSTED} when more than 10,000 records match
 * <li>{@code INVALID_ARGUMENT} when the filter does not fit the collection
 * </ul>
 *
 * @param <M> the type of the records: {@link JsonObject}, or a message from a proto file
 */
public class Watch<M> extends BackendStream<RecordChange<M>, Watch<M>> {

  private final RecordType<M> type;
  private final ResponseStream<WatchRecordsRequest, WatchRecordsResponse> responses;
  private final Map<String, String> etagsById = new HashMap<>();
  private final Set<String> missingIds = new HashSet<>();

  Watch(Backend backend, RecordType<M> type, Query query) {
    super(backend.vertx().getOrCreateContext());
    this.type = type;
    this.responses = backend.stream(RecordServiceGrpcClient.WatchRecords, WatchRecordsRequest.newBuilder().setQuery(query)
        .build(), context);
    responses.openHandler(_ -> missingIds.addAll(etagsById.keySet())).handler(this::handleResponse).end().onComplete(this::end);
  }

  /**
   * Ends this watch. Its handler is not called again.
   *
   * @return a future that completes when the watch has ended
   */
  public Future<Void> close() {
    clear();
    return responses.close();
  }

  @Override
  void startSource() {
    responses.start();
  }

  @Override
  void pauseSource() {
    responses.pause();
  }

  @Override
  void resumeSource() {
    responses.resume();
  }

  private void handleResponse(WatchRecordsResponse response) {
    switch (response.getChangeCase()) {
      case ADDED -> putRecord(response.getAdded());
      case CHANGED -> putRecord(response.getChanged());
      case REMOVED_ID -> removeRecord(response.getRemovedId());
      case READY -> {
        List.copyOf(missingIds).forEach(this::removeRecord);
        missingIds.clear();
      }
      case CHANGE_NOT_SET -> throw new IllegalStateException("The backend sent an empty change.");
    }
  }

  private void putRecord(Any any) {
    M record = type.unpack(any);
    String id = type.getId(record);
    String etag = type.getEtag(record);
    String lastEtag = etagsById.put(id, etag);
    missingIds.remove(id);
    if (lastEtag == null) {
      write(List.of(new Added<>(record)));
    } else if (!lastEtag.equals(etag)) {
      write(List.of(new Changed<>(record)));
    }
  }

  private void removeRecord(String id) {
    missingIds.remove(id);
    if (etagsById.remove(id) != null) {
      write(List.of(new Removed<>(id)));
    }
  }
}
