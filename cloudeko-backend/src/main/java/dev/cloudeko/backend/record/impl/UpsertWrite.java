package dev.cloudeko.backend.record.impl;

import com.google.protobuf.FieldMask;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.api.v1.UpsertRecord;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.Optional;

class UpsertWrite extends NewRecordWrite {
  private static final FieldMask EVERY_FIELD = FieldMask.newBuilder().addPaths("*").build();

  private final List<String> uniqueFields;

  UpsertWrite(RecordStore store, UpsertRecord request) {
    super(store, request.getRecord(), request.getTransformsList(), "");
    this.uniqueFields = request.getUniqueFieldsCount() == 0
        ? List.of(Collection.ID)
        : List.copyOf(request.getUniqueFieldsList());
    if (!uniqueFields.equals(List.of(Collection.ID)) && !store.getCollection().getUniqueFields().contains(uniqueFields)) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '" + store.getName()
          + "' has no unique index on '" + String.join("', '", uniqueFields) + "'.");
    }
  }

  @Override
  Filter createExistingFilter(StoredRecord record) {
    return Filter.or(super.createExistingFilter(record), record.createFilter(uniqueFields));
  }

  @Override
  public Future<WriteResponse> execute(WriteBatch batch) {
    StoredRecord record = toRecord(batch);
    Filter sameFields = record.createFilter(uniqueFields);
    WriteAccess access = getStore().createWriteAccess(batch);
    return Future.all(access.createNewRecordFilter(record, Rule.Action.CREATE), access.createNewRecordFilter(record,
        Rule.Action.UPDATE))
        .compose(_ -> updateExisting(batch, record, sameFields))
        .compose(result -> result.isPresent() ? Future.succeededFuture(result) : getStore().createIfAbsent(batch, record))
        .compose(result -> result.isPresent() ? Future.succeededFuture(result) : updateExisting(batch, record, sameFields))
        .map(result -> toResponse(result.orElseThrow(() -> new StatusException(GrpcStatus.ALREADY_EXISTS,
            "Another record of '" + getStore().getName() + "' has the same id or the same unique fields."))));
  }

  private Future<Optional<StoredRecord>> updateExisting(WriteBatch batch, StoredRecord record, Filter sameFields) {
    ChangeSet changes = new RecordInput(getStore().getBackend(), batch, List.of()).toChanges(record, EVERY_FIELD);
    return getStore().createWriteAccess(batch).lockRecord(sameFields, Rule.Action.UPDATE)
        .compose(storedRecord -> storedRecord.isPresent()
            ? update(batch, storedRecord.get(), record.getEtag(), changes).map(Optional::of)
            : Future.succeededFuture(storedRecord));
  }
}
