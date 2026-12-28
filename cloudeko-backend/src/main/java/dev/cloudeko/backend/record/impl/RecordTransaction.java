package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.access.internal.AccessClient;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.backend.permission.internal.BindingService;
import dev.cloudeko.backend.storage.internal.EventBackend;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.eventbus.DeliveryOptions;
import io.vertx.core.json.JsonArray;
import io.vertx.ext.auth.User;
import java.lang.System.Logger.Level;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;

class RecordTransaction {

  private static final System.Logger LOGGER = System.getLogger(RecordTransaction.class.getName());
  private static final int MAX_ATTEMPTS = 5;
  private static final long FIRST_PAUSE = 10;
  private final Vertx vertx;
  private final StoreCatalog stores;
  private final AccessClient access;
  private final StatusTranslation statuses;
  private final InstantSource clock;
  private final EventBackend events;

  RecordTransaction(Vertx vertx, StoreCatalog stores, AccessClient access, StatusTranslation statuses,
      InstantSource clock) {
    this.vertx = vertx;
    this.stores = stores;
    this.access = access;
    this.statuses = statuses;
    this.clock = clock;
    this.events = new EventBackend(stores.getDatabase());
  }

  Future<List<WriteResponse>> execute(User user, List<RecordWrite> writes) {
    return execute(user, writes, 1);
  }

  private Future<List<WriteResponse>> execute(User user, List<RecordWrite> writes, int attempt) {
    WriteBatch batch = new WriteBatch(user, clock.instant());
    Supplier<Future<List<WriteResponse>>> work = () -> prepare(writes, batch).compose(_ -> stores.getDatabase().transaction(
        _ -> write(writes, batch)));
    Future<List<WriteResponse>> transaction = writes.stream().anyMatch(RecordWrite::isLockRequired)
        ? vertx.sharedData().withLocalLock(BindingService.LOCK, BindingService.LOCK_TIMEOUT_MILLIS, work)
        : work.get();
    return transaction.compose(responses -> complete(batch).map(responses),
        failure -> attempt < MAX_ATTEMPTS && (batch.isOutdated() || statuses.isConflict(failure))
            ? vertx.timer(ThreadLocalRandom.current().nextLong(1, FIRST_PAUSE << attempt), TimeUnit.MILLISECONDS)
                .compose(_ -> execute(user, writes, attempt + 1))
            : deleteUnusedAccess(batch.getUnusedAccessAfterFailure()).compose(_ -> Future.failedFuture(failure)));
  }

  private Future<Void> prepare(List<RecordWrite> writes, WriteBatch batch) {
    Future<Void> work = Future.succeededFuture();
    for (RecordWrite write : writes) {
      work = work.compose(_ -> write.prepare(batch));
    }
    return work;
  }

  private Future<List<WriteResponse>> write(List<RecordWrite> writes, WriteBatch batch) {
    List<WriteResponse> responses = new ArrayList<>();
    Future<Void> work = Future.succeededFuture();
    for (RecordWrite write : writes) {
      work = work.compose(_ -> write.execute(batch)).compose(response -> {
        responses.add(response);
        return Future.succeededFuture();
      });
    }
    return work
        .compose(
            _ -> events.insertEvents(batch.getChanges().stream().flatMap(change -> change.toEvents(batch.getUser()).stream())
                .toList()))
        .map(responses);
  }

  private Future<Void> complete(WriteBatch batch) {
    DeliveryOptions options = new DeliveryOptions().setLocalOnly(true);
    batch.getChanges().stream().map(RecordChange::record).collect(Collectors.groupingBy(record -> record.collection().getName(),
        Collectors.mapping(StoredRecord::getId, Collectors.toList()))).forEach(
            (collection, ids) -> vertx.eventBus().publish(
                stores.getCollections().getRecordAddress(collection), new JsonArray(ids), options));
    if (batch.getChanges().stream().anyMatch(RecordChange::isResourceChange)) {
      vertx.eventBus().publish(access.getAddress(), null, options);
    }
    Future<Void> work = deleteUnusedAccess(batch.getUnusedAccess());
    for (Supplier<Future<Void>> completion : batch.getCompletions()) {
      work = work.compose(_ -> completion.get()).recover(failure -> {
        LOGGER.log(Level.WARNING, "The sessions of a disabled account cannot be ended.", failure);
        return Future.succeededFuture();
      });
    }
    return work;
  }

  private Future<Void> deleteUnusedAccess(Set<ResourceName> records) {
    if (records.isEmpty()) {
      return Future.succeededFuture();
    }
    return vertx.sharedData().withLocalLock(BindingService.LOCK, BindingService.LOCK_TIMEOUT_MILLIS, () -> {
      Future<Void> work = Future.succeededFuture();
      for (ResourceName record : records) {
        work = work.compose(_ -> stores.getStore(record.collection()).deleteUnusedAccess(record.id(), clock.instant()));
      }
      return work;
    }).recover(failure -> {
      LOGGER.log(Level.WARNING, "The bindings of a deleted record cannot be deleted. They give nobody access.", failure);
      return Future.succeededFuture();
    });
  }
}
