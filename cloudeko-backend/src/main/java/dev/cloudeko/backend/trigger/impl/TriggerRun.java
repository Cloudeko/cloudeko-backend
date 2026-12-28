package dev.cloudeko.backend.trigger.impl;

import com.google.protobuf.Any;
import com.google.protobuf.ByteString;
import com.google.protobuf.InvalidProtocolBufferException;
import dev.cloudeko.backend.api.v1.WriteEvent;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.storage.v1.EventEntity;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.List;

class TriggerRun extends CollectionStream<WriteEvent> {

  private final Collection collection;
  private final Trigger trigger;

  TriggerRun(Vertx vertx, CollectionCatalog catalog, Collection collection, Trigger trigger) {
    super(vertx, catalog, collection);
    this.collection = collection;
    this.trigger = trigger;
    subscribe(catalog.getRecordAddress(collection.getName()), _ -> refresh());
  }

  @Override
  protected Future<List<WriteEvent>> readMessages() {
    return trigger.claimEvents(this).map(events -> events.stream().map(this::toMessage).toList());
  }

  private WriteEvent toMessage(EventEntity event) {
    WriteEvent.Builder message = WriteEvent.newBuilder().setId(event.getId()).setTime(event.getCreateTime()).setAccount(
        event.getAccount()).setTransaction(event.getTransactionId());
    if (event.hasBefore()) {
      message.setBefore(toRecord(event.getBefore()));
    }
    if (event.hasAfter()) {
      message.setAfter(toRecord(event.getAfter()));
    }
    return message.build();
  }

  private Any toRecord(ByteString entity) {
    try {
      return collection.format().write(collection.entityPrototype().newBuilderForType().mergeFrom(entity).build());
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("A stored event of '" + collection.getName() + "' cannot be read.", failure);
    }
  }
}
