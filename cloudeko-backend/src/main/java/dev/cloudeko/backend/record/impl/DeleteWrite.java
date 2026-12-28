package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.DeleteRecord;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.util.List;

class DeleteWrite extends SingleWrite {
  private final DeleteRecord request;

  DeleteWrite(RecordStore store, DeleteRecord request) {
    super(store);
    this.request = request;
  }

  @Override
  public Future<WriteResponse> execute(WriteBatch batch) {
    return getStore().createWriteAccess(batch).lockRecord(Filter.eq(Collection.ID, request.getId()), Rule.Action.DELETE)
        .compose(
            record -> record.isPresent()
                ? deleteRecord(batch, record.get())
                : Future.succeededFuture(WriteResponse.getDefaultInstance()));
  }

  private Future<WriteResponse> deleteRecord(WriteBatch batch, StoredRecord record) {
    record.checkEtag(request.getEtag());
    return getStore().delete(batch, List.of(record)).map(toResponse(record));
  }
}
