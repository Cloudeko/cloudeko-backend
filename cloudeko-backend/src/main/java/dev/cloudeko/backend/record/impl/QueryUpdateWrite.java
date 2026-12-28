package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.api.v1.UpdateRecords;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

class QueryUpdateWrite extends QueryWrite {
  private final StoreCatalog stores;
  private final UpdateRecords request;

  QueryUpdateWrite(StoreCatalog stores, UpdateRecords request) {
    super(stores.getStore(request.getQuery().getCollection()), request.getQuery());
    this.stores = stores;
    this.request = request;
  }

  @Override
  public Future<WriteResponse> execute(WriteBatch batch) {
    ChangeSet changes = new RecordInput(getStore().getBackend(), batch, request.getTransformsList()).toChanges(readValues(),
        request
            .getFields());
    return lockRecords(batch, Rule.Action.UPDATE)
        .compose(records -> getStore().updateWithRules(batch, records, changes))
        .map(records -> WriteResponse.newBuilder().setCount(records.size()).build());
  }

  private StoredRecord readValues() {
    RecordBackend records = getStore().getBackend();
    if (!request.hasValues()) {
      return records.toStoredRecord(records.prototype());
    }
    String collection = stores.getCollectionName(request.getValues());
    if (!collection.equals(getStore().getName())) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'values' is a record of '" + collection
          + "', but the query is for '" + getStore().getName() + "'.");
    }
    return records.read(request.getValues());
  }
}
