package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Message;
import dev.cloudeko.aip.aip158.Page;
import dev.cloudeko.aip.aip158.PageRequest;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.data.Table;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.time.InstantSource;
import java.util.List;

record RecordQuery(RecordStore store, InstantSource clock, String filter, Filter accessFilter) {

  Future<Page<StoredRecord>> listPage(String orderBy, int size, String token) {
    Table<Message> table = store.getBackend().getUnexpiredTable(clock.instant());
    return table.page(table.query().where(accessFilter), new PageRequest(filter, orderBy, size, token)).map(page -> new Page<>(
        page.items().stream().map(store.getBackend()::toStoredRecord).toList(), page.nextPageToken(), page.totalSize()));
  }

  Future<List<StoredRecord>> listByIds(List<String> ids) {
    Table<Message> table = store.getBackend().getUnexpiredTable(clock.instant());
    return table.list(table.query(filter, "").where(Filter.and(accessFilter, store.createIdFilter(ids))))
        .map(entities -> entities.stream()
            .map(store.getBackend()::toStoredRecord).toList());
  }

  Future<Long> count() {
    Table<Message> table = store.getBackend().getUnexpiredTable(clock.instant());
    return table.count(table.query(filter, "").where(accessFilter));
  }
}
