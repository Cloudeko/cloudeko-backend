package dev.cloudeko.backend.storage.internal;

import dev.cloudeko.backend.storage.v1.EventEntity;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.Direction;
import dev.cloudeko.database.Query;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.util.List;

public record EventBackend(Database database) implements Backend<EventEntity, Long> {

  @Override
  public EventEntity prototype() {
    return EventEntity.getDefaultInstance();
  }

  public Future<Void> insertEvents(List<EventEntity> events) {
    return new InsertSequence<>(table()).insert(events);
  }

  public Future<List<EventEntity>> listNext(String collection, String trigger, List<String> excludedRecords, int count) {
    Query events = query().where(createTriggerFilter(collection, trigger));
    Query next = excludedRecords.isEmpty() ? events : events.where(Filter.nin("record_id", excludedRecords));
    return list(next.orderBy("sequence", Direction.ASC).limit(count));
  }

  public Future<Void> deleteEvent(String collection, String trigger, String id) {
    return execute(delete().where(Filter.and(createTriggerFilter(collection, trigger), Filter.eq("id", id)))).mapEmpty();
  }

  private Filter createTriggerFilter(String collection, String trigger) {
    return Filter.and(Filter.eq("collection", collection), Filter.eq("trigger_name", trigger));
  }
}
