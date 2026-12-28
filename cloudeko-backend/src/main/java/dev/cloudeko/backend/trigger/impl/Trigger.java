package dev.cloudeko.backend.trigger.impl;

import dev.cloudeko.backend.storage.internal.EventBackend;
import dev.cloudeko.backend.storage.v1.EventEntity;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * One trigger of a collection, with the calls that run it. An event is claimed before it is sent to a call. The next
 * event of the same record is not sent until the claimed one was acknowledged, which keeps the writes of a record in
 * order.
 */
class Trigger {

  private static final long LOCK_TIMEOUT_MILLIS = 60_000;
  private static final int MAX_CLAIMS = 1_000;
  private static final int MAX_CLAIMS_PER_RUN = 100;
  private static final int MAX_CLAIMS_PER_READ = 25;

  private final Vertx vertx;
  private final EventBackend events;
  private final TriggerName name;
  private final List<TriggerRun> runs = new ArrayList<>();
  private final Map<String, Claim> claimsByEvent = new HashMap<>();

  Trigger(Vertx vertx, EventBackend events, TriggerName name) {
    this.vertx = vertx;
    this.events = events;
    this.name = name;
  }

  void addRun(TriggerRun run) {
    runs.add(run);
    run.getCloseFuture().onComplete(_ -> {
      runs.remove(run);
      claimsByEvent.values().removeIf(claim -> claim.run() == run);
      List.copyOf(runs).forEach(TriggerRun::refresh);
    });
  }

  Future<List<EventEntity>> claimEvents(TriggerRun run) {
    return vertx.sharedData().withLocalLock("cloudeko-backend.trigger." + name, LOCK_TIMEOUT_MILLIS, () -> {
      long claimCount = claimsByEvent.values().stream().filter(claim -> claim.run() == run).count();
      long limit = Math.min(MAX_CLAIMS_PER_RUN - claimCount, MAX_CLAIMS - claimsByEvent.size());
      if (limit <= 0) {
        return Future.succeededFuture(List.of());
      }
      Set<String> records = claimsByEvent.values().stream().map(Claim::record).collect(Collectors.toSet());
      return events
          .listNext(name.collection(), name.trigger(), List.copyOf(records), (int) Math.min(limit, MAX_CLAIMS_PER_READ))
          .compose(
              entities -> {
                List<EventEntity> next = run.getCloseFuture().isComplete()
                    ? List.of()
                    : entities.stream().filter(event -> records.add(event.getRecordId())).toList();
                next.forEach(event -> claimsByEvent.put(event.getId(), new Claim(run, event.getRecordId())));
                return Future.succeededFuture(next);
              });
    });
  }

  Future<Void> acknowledge(String event) {
    return events.deleteEvent(name.collection(), name.trigger(), event).onSuccess(_ -> {
      claimsByEvent.remove(event);
      List.copyOf(runs).forEach(TriggerRun::refresh);
    });
  }

  private record Claim(TriggerRun run, String record) {
  }
}
