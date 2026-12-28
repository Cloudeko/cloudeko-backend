package dev.cloudeko.backend.trigger.internal;

import dev.cloudeko.backend.api.v1.WriteEvent;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import io.vertx.core.Future;

/**
 * Sends the stored events of triggers to services. A method fails with {@code NOT_FOUND} when the collection has no
 * such trigger.
 */
public interface TriggerService {

  /**
   * Returns a stream with the events of a trigger. When several streams run the same trigger, each event goes to one
   * of them. The next event of a record follows after the previous one was acknowledged. An event is sent again when
   * its stream ends before the acknowledgment.
   */
  CollectionStream<WriteEvent> startRun(String collection, String trigger);

  /**
   * Deletes an event that a service has processed.
   */
  Future<Void> acknowledge(String collection, String trigger, String event);
}
