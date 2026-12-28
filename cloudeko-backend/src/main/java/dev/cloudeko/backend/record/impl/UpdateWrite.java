package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.api.v1.UpdateRecord;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

class UpdateWrite extends SingleWrite {
  private final UpdateRecord request;

  UpdateWrite(RecordStore store, UpdateRecord request) {
    super(store);
    this.request = request;
  }

  @Override
  public Future<WriteResponse> execute(WriteBatch batch) {
    StoredRecord values = getStore().getBackend().read(request.getRecord());
    ChangeSet changes = new RecordInput(getStore().getBackend(), batch, request.getTransformsList()).toChanges(values, request
        .getFields());
    return getStore().createWriteAccess(batch).lockRecord(Filter.eq(Collection.ID, values.getId()), Rule.Action.UPDATE)
        .map(record -> record.orElseThrow(() -> new StatusException(GrpcStatus.NOT_FOUND, "Record '" + values.getId()
            + "' of '" + getStore().getName() + "' does not exist.")))
        .compose(record -> update(batch, record, values.getEtag(), changes))
        .map(this::toResponse);
  }
}
