package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.database.LockMode;
import io.vertx.core.Future;
import java.util.List;

abstract class QueryWrite implements RecordWrite {
  private final RecordStore store;
  private final String filter;

  QueryWrite(RecordStore store, Query query) {
    this.store = store;
    this.filter = query.getFilter();
  }

  RecordStore getStore() {
    return store;
  }

  String getFilter() {
    return filter;
  }

  Future<List<StoredRecord>> lockRecords(WriteBatch batch, Rule.Action action) {
    return store.createWriteAccess(batch).lockRecords(filter, LockMode.UPDATE, List.of(Rule.Action.LIST, action));
  }
}
