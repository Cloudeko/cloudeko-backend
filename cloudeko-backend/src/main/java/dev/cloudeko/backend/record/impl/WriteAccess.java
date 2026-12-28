package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.Decision;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.data.Table;
import dev.cloudeko.database.Direction;
import dev.cloudeko.database.LockMode;
import dev.cloudeko.database.Query;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.Optional;

class WriteAccess {

  private static final int MAX_RECORDS = 10_000;

  private final RecordStore store;
  private final WriteBatch batch;

  WriteAccess(RecordStore store, WriteBatch batch) {
    this.store = store;
    this.batch = batch;
  }

  Future<Optional<StoredRecord>> lockRecord(Filter filter, Rule.Action action) {
    Table<Message> table = store.getBackend().getUnexpiredTable(batch.getTime());
    return table.first(table.query().where(filter).lock(LockMode.UPDATE)).compose(entity -> {
      if (entity.isEmpty()) {
        return Future.succeededFuture(Optional.empty());
      }
      StoredRecord record = store.getBackend().toStoredRecord(entity.get());
      return createRecordFilter(record, action).compose(rule -> isMatching(rule, List.of(record))).map(isMatching -> isMatching
          ? Optional.of(record)
          : Optional.empty());
    });
  }

  Future<List<StoredRecord>> lockRecords(String filter, LockMode mode, List<Rule.Action> actions) {
    Table<Message> table = store.getBackend().getUnexpiredTable(batch.getTime());
    Query query = table.query(filter, "").orderBy(Collection.ID, Direction.ASC).limit(MAX_RECORDS + 1L).lock(mode);
    return Future.all(actions.stream().map(action -> store.getStores().getPermissions().createListFilter(batch.getUser(), store
        .getCollection(), action, filter)).toList())
        .compose(rules -> table.list(query.where(Filter.and(rules.<Filter> list()))))
        .compose(entities -> entities.size() > MAX_RECORDS
            ? Future.failedFuture(new StatusException(GrpcStatus.RESOURCE_EXHAUSTED, "More than " + MAX_RECORDS
                + " records of '" + store.getName() + "' match the filter. Write them in parts."))
            : Future.succeededFuture(entities.stream().map(store.getBackend()::toStoredRecord).toList()));
  }

  Future<Filter> createRecordFilter(StoredRecord record, Rule.Action action) {
    return store.getStores().getPermissions().createRecordFilter(batch.getUser(), record, action);
  }

  Future<Filter> createNewRecordFilter(StoredRecord record, Rule.Action action) {
    return store.getStores().getPermissions().createNewRecordFilter(batch.getUser(), record, action);
  }

  Future<Void> checkRules(Filter rule, Rule.Action action, List<StoredRecord> records) {
    return isMatching(rule, records).compose(isMatching -> isMatching
        ? Future.succeededFuture()
        : Future.failedFuture(new StatusException(GrpcStatus.PERMISSION_DENIED, "The rules of '" + store.getName() + "' for the"
            + " action '" + action + "' do not allow this write.")));
  }

  Future<Boolean> isMatching(Filter rule, List<StoredRecord> records) {
    return rule.equals(Decision.EVERY_RECORD)
        ? Future.succeededFuture(true)
        : store.getBackend()
            .count(store.getBackend().query().where(Filter.and(store.createIdFilter(store.getIds(records)), rule))).map(
                count -> count == records.size());
  }
}
