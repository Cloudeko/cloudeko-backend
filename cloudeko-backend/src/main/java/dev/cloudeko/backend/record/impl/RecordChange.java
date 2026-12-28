package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.backend.storage.v1.EventEntity;
import io.vertx.ext.auth.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

sealed interface RecordChange {
  Optional<StoredRecord> findPrevious();

  Optional<StoredRecord> findCurrent();

  StoredRecord record();

  default boolean isResourceChange() {
    return record().collection().isResource() && (findPrevious().isEmpty() || findCurrent().isEmpty());
  }

  default List<EventEntity> toEvents(User user) {
    EventEntity.Builder event = EventEntity.newBuilder()
        .setService(record().collection().service())
        .setCollection(record().collection().getName())
        .setRecordId(record().getId());
    findPrevious().ifPresent(record -> event.setBefore(record.entity().toByteString()));
    findCurrent().ifPresent(record -> event.setAfter(record.entity().toByteString()));
    if (user.subject() != null) {
      event.setAccount(user.subject()).setTransactionId(user.principal().getString("txn", ""));
    }
    return record().collection().options().getTriggersList().stream().map(trigger -> event.clone().setId(UUID.randomUUID()
        .toString()).setTriggerName(trigger).build()).toList();
  }

  record Creation(StoredRecord record) implements RecordChange {
    @Override
    public Optional<StoredRecord> findPrevious() {
      return Optional.empty();
    }

    @Override
    public Optional<StoredRecord> findCurrent() {
      return Optional.of(record);
    }
  }

  record Update(StoredRecord previous, StoredRecord record) implements RecordChange {
    @Override
    public Optional<StoredRecord> findPrevious() {
      return Optional.of(previous);
    }

    @Override
    public Optional<StoredRecord> findCurrent() {
      return Optional.of(record);
    }
  }

  record Deletion(StoredRecord record) implements RecordChange {
    @Override
    public Optional<StoredRecord> findPrevious() {
      return Optional.of(record);
    }

    @Override
    public Optional<StoredRecord> findCurrent() {
      return Optional.empty();
    }
  }
}
