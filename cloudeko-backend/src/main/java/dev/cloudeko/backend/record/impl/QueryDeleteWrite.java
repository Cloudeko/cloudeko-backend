package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.DeleteRecords;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.core.Future;
import java.util.List;

class QueryDeleteWrite extends QueryWrite {
  private final boolean returnsRecords;

  QueryDeleteWrite(RecordStore store, DeleteRecords request) {
    super(store, request.getQuery());
    this.returnsRecords = request.getReturnRecords();
  }

  @Override
  public Future<WriteResponse> execute(WriteBatch batch) {
    return lockRecords(batch, Rule.Action.DELETE).compose(records -> getStore().delete(batch, records).map(toResponse(
        records)));
  }

  private WriteResponse toResponse(List<StoredRecord> records) {
    WriteResponse.Builder response = WriteResponse.newBuilder().setCount(records.size());
    if (returnsRecords) {
      response.addAllRecords(records.stream().map(getStore().getBackend()::write).toList());
    }
    return response.build();
  }
}
