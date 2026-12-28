package dev.cloudeko.backend.client;

import dev.cloudeko.backend.client.impl.RecordType;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.Objects;
import java.util.function.Function;

/**
 * Runs a function for every write to a collection. {@link ServiceBackend#trigger(String, String)} returns it.
 *
 * <p>
 * A collection declares its triggers with {@link Collection#addTrigger(String)}. From then on, the backend stores an
 * event for every record that is created, updated, or deleted. It stores the event in the same transaction as the
 * write, and deletes it after the function has processed it. Writes that happen while the service does not run are
 * processed when it starts again.
 *
 * <pre>{@code
 * Trigger<JsonObject> trigger = backend.trigger("alarms", "notify");
 *
 * trigger.start(event -> webClient.postAbs("https://hooks.example.com/alarms")
 *     .sendJsonObject(new JsonObject().put("event", event.id()))
 *     .mapEmpty());
 * }</pre>
 *
 * <h2>Order and repetition</h2>
 *
 * <ul>
 * <li>The events of one record are processed one after another, in the order of the writes. The events of different
 * records are processed at the same time.
 * <li>An event can be processed more than once, for example when the service stops before the function has finished.
 * The {@linkplain TriggerEvent#id() id} of the event is the same each time, so the function can recognize it.
 * <li>When several programs run the same trigger, each event is processed by one of them.
 * </ul>
 *
 * @param <M> the type of the records: {@link JsonObject}, or a message from a proto file
 * @see Watch
 */
public class Trigger<M> {

  private final ServiceBackend backend;
  private final RecordType<M> type;
  private final String name;
  private TriggerRun<M> run;

  Trigger(ServiceBackend backend, RecordType<M> type, String name) {
    this.backend = backend;
    this.type = type;
    this.name = Objects.requireNonNull(name, "name");
  }

  /**
   * Returns the name of this trigger.
   *
   * @return the name
   */
  public String getName() {
    return name;
  }

  /**
   * Starts this trigger. It runs until {@link #stop()} is called.
   *
   * <p>
   * The function gets one event at a time for each record, and returns a future that completes when the event is
   * processed. When that future fails, the function runs again for the same event. The first delay is 1 s, and it grows
   * up to 5 min. Later events of the same record wait until then.
   *
   * @param function the function that processes an event
   * @return a future that completes when the trigger has started. It fails with {@code NOT_FOUND} when the collection
   * does not declare this trigger, and with an {@link IllegalStateException} when the trigger is already running
   */
  public synchronized Future<Void> start(Function<TriggerEvent<M>, Future<Void>> function) {
    if (run != null && run.isRunning()) {
      return Future.failedFuture(new IllegalStateException("Trigger '" + name + "' is already running."));
    }
    run = new TriggerRun<>(backend, type, name, Objects.requireNonNull(function, "function"));
    return run.start();
  }

  /**
   * Stops this trigger. The backend keeps new events until it starts again.
   *
   * @return a future that completes when every function that was still running has finished
   */
  public synchronized Future<Void> stop() {
    return run == null ? Future.succeededFuture() : run.stop();
  }
}
