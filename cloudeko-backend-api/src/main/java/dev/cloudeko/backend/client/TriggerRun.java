package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AcknowledgeEventRequest;
import dev.cloudeko.backend.api.v1.RunTriggerRequest;
import dev.cloudeko.backend.api.v1.TriggerServiceGrpcClient;
import dev.cloudeko.backend.api.v1.WriteEvent;
import dev.cloudeko.backend.client.RecordWrite.Created;
import dev.cloudeko.backend.client.RecordWrite.Deleted;
import dev.cloudeko.backend.client.RecordWrite.Updated;
import dev.cloudeko.backend.client.impl.GrowingDelay;
import dev.cloudeko.backend.client.impl.RecordType;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Timer;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

class TriggerRun<M> {

  private static final System.Logger LOGGER = System.getLogger(TriggerRun.class.getName());
  private static final Duration FIRST_DELAY = Duration.ofSeconds(1);
  private static final Duration LONGEST_DELAY = Duration.ofMinutes(5);

  private final ServiceBackend backend;
  private final Context context;
  private final RecordType<M> type;
  private final String name;
  private final Function<TriggerEvent<M>, Future<Void>> function;
  private final ResponseStream<RunTriggerRequest, WriteEvent> stream;
  private final Map<String, Future<Void>> workByEvent = new HashMap<>();
  private final Set<Timer> delays = new HashSet<>();

  TriggerRun(ServiceBackend backend, RecordType<M> type, String name, Function<TriggerEvent<M>, Future<Void>> function) {
    this.backend = backend;
    this.context = backend.vertx().getOrCreateContext();
    this.type = type;
    this.name = name;
    this.function = function;
    this.stream = backend.stream(TriggerServiceGrpcClient.RunTrigger, RunTriggerRequest.newBuilder().setCollection(type
        .getName()).setTrigger(name).build(), context).handler(this::handleEvent);
  }

  Future<Void> start() {
    return stream.start().onSuccess(_ -> stream.end().onFailure(failure -> LOGGER.log(Level.ERROR, "Trigger '" + name
        + "' of '" + type.getName() + "' has stopped.", failure)));
  }

  boolean isRunning() {
    return !stream.end().isComplete();
  }

  Future<Void> stop() {
    Promise<Void> stop = Promise.promise();
    stream.close().onComplete(_ -> context.runOnContext(_ -> {
      List.copyOf(delays).forEach(Timer::cancel);
      Future.join(List.copyOf(workByEvent.values())).<Void> transform(_ -> Future.succeededFuture()).onComplete(stop);
    }));
    return stop.future();
  }

  private void handleEvent(WriteEvent event) {
    if (workByEvent.containsKey(event.getId())) {
      return;
    }
    TriggerEvent<M> triggerEvent = toEvent(event);
    AcknowledgeEventRequest acknowledgement = AcknowledgeEventRequest.newBuilder().setCollection(type.getName()).setTrigger(
        name).setEvent(event.getId()).build();
    Future<Void> work = retry(event.getId(), () -> function.apply(triggerEvent), new GrowingDelay(FIRST_DELAY,
        LONGEST_DELAY)).compose(
            _ -> retry(event.getId(), () -> backend.send(TriggerServiceGrpcClient.AcknowledgeEvent,
                acknowledgement).mapEmpty(), new GrowingDelay(FIRST_DELAY, LONGEST_DELAY)));
    workByEvent.put(event.getId(), work);
    work.onComplete(_ -> context.runOnContext(_ -> workByEvent.remove(event.getId(), work)));
  }

  private Future<Void> retry(String event, Supplier<Future<Void>> action, GrowingDelay delay) {
    return Future.<Void> succeededFuture().compose(_ -> action.get()).recover(failure -> {
      if (!isRunning()) {
        return Future.failedFuture(failure);
      }
      Duration time = delay.next();
      LOGGER.log(Level.WARNING, "Trigger '" + name + "' of '" + type.getName() + "' failed for the event '" + event
          + "' and runs again in " + time.toSeconds() + " s.", failure);
      Promise<Void> next = Promise.promise();
      context.runOnContext(_ -> {
        Timer timer = backend.vertx().timer(time.toMillis(), TimeUnit.MILLISECONDS);
        delays.add(timer);
        timer.onComplete(_ -> delays.remove(timer)).onComplete(next);
      });
      return next.future().compose(_ -> retry(event, action, delay));
    });
  }

  private TriggerEvent<M> toEvent(WriteEvent event) {
    Instant time = Instant.ofEpochSecond(event.getTime().getSeconds(), event.getTime().getNanos());
    return new TriggerEvent<>(event.getId(), time, event.getAccount(), event.getTransaction(), toWrite(event));
  }

  private RecordWrite<M> toWrite(WriteEvent event) {
    if (!event.hasBefore()) {
      return new Created<>(type.unpack(event.getAfter()));
    }
    return event.hasAfter()
        ? new Updated<>(type.unpack(event.getBefore()), type.unpack(event.getAfter()))
        : new Deleted<>(type.unpack(event.getBefore()));
  }
}
