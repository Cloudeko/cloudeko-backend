package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.core.Future;
import java.util.List;

abstract class SingleWrite implements RecordWrite {
  private final RecordStore store;

  SingleWrite(RecordStore store) {
    this.store = store;
  }

  RecordStore getStore() {
    return store;
  }

  Future<StoredRecord> update(WriteBatch batch, StoredRecord record, String etag, ChangeSet changes) {
    record.checkEtag(etag);
    return store.updateWithRules(batch, List.of(record), changes).map(List::getFirst);
  }

  WriteResponse toResponse(StoredRecord record) {
    return WriteResponse.newBuilder().setCount(1).addRecords(store.getBackend().write(record)).build();
  }
}
