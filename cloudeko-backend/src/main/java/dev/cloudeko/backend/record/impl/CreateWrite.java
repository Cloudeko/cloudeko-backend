package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.CreateRecord;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.core.Future;

class CreateWrite extends NewRecordWrite {

  private final boolean isIfAbsent;

  CreateWrite(RecordStore store, CreateRecord request) {
    super(store, request.getRecord(), request.getTransformsList(), request.getPassword());
    this.isIfAbsent = request.getIfAbsent();
  }

  @Override
  public Future<WriteResponse> execute(WriteBatch batch) {
    StoredRecord record = toRecord(batch);
    return isIfAbsent
        ? getStore().createIfAbsent(batch, record).map(entity -> entity.map(this::toResponse).orElse(WriteResponse
            .getDefaultInstance()))
        : getStore().create(batch, record).map(this::toResponse);
  }
}
