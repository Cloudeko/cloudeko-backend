package dev.cloudeko.backend.trigger.impl;

import dev.cloudeko.backend.api.v1.WriteEvent;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.storage.internal.EventBackend;
import dev.cloudeko.backend.trigger.internal.TriggerService;
import dev.cloudeko.data.Database;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.HashMap;
import java.util.Map;

public class TriggerServiceImpl implements TriggerService {

  private final Vertx vertx;
  private final CollectionCatalog catalog;
  private final EventBackend events;
  private final Map<TriggerName, Trigger> triggersByName = new HashMap<>();

  public TriggerServiceImpl(Vertx vertx, Database database, CollectionCatalog catalog) {
    this.vertx = vertx;
    this.catalog = catalog;
    this.events = new EventBackend(database);
  }

  @Override
  public CollectionStream<WriteEvent> startRun(String collection, String name) {
    Trigger trigger = getTrigger(collection, name);
    TriggerRun run = new TriggerRun(vertx, catalog, catalog.getCollection(collection), trigger);
    trigger.addRun(run);
    return run;
  }

  @Override
  public Future<Void> acknowledge(String collection, String trigger, String event) {
    return getTrigger(collection, trigger).acknowledge(event);
  }

  private Trigger getTrigger(String collectionName, String trigger) {
    Collection collection = catalog.getCollection(collectionName);
    if (!collection.options().getTriggersList().contains(trigger)) {
      throw new StatusException(GrpcStatus.NOT_FOUND, "Collection '" + collectionName + "' has no trigger '" + trigger
          + "'.");
    }
    return triggersByName.computeIfAbsent(new TriggerName(collectionName, trigger), name -> new Trigger(vertx, events,
        name));
  }
}
