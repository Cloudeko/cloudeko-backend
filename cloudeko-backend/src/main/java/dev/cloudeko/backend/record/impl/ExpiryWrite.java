package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.database.Direction;
import io.vertx.core.Future;

class ExpiryWrite implements RecordWrite {

  static final int MAX_RECORDS = 1_000;
  private final RecordStore store;

  ExpiryWrite(RecordStore store) {
    this.store = store;
  }

  @Override
  public Future<WriteResponse> execute(WriteBatch batch) {
    RecordBackend records = store.getBackend();
    return records
        .lockRecords(records.query().where(records.createExpiredFilter(batch.getTime())).orderBy(Collection.ID, Direction.ASC)
            .limit(MAX_RECORDS))
        .compose(
            page -> store.delete(batch, page).map(WriteResponse.newBuilder().setCount(page.size())
                .build()));
  }
}
