package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Any;
import dev.cloudeko.backend.api.v1.FieldTransform;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

abstract class NewRecordWrite extends SingleWrite {

  private final StoredRecord values;
  private final boolean hasId;
  private final List<FieldTransform> transforms;
  private final String password;

  NewRecordWrite(RecordStore store, Any message, List<FieldTransform> transforms, String password) {
    super(store);
    if (!password.isEmpty() && !store.getCollection().isAccount()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'password' is for accounts, but the records of '"
          + store.getName() + "' are none.");
    }
    StoredRecord input = store.getBackend().read(message);
    this.values = store.withDefaults(input);
    this.hasId = !input.getId().isEmpty();
    this.transforms = transforms;
    this.password = password;
  }

  @Override
  public boolean isLockRequired() {
    return hasId && getStore().hasAccess();
  }

  @Override
  public Future<Void> prepare(WriteBatch batch) {
    StoredRecord record = toRecord(batch);
    return getStore().prepareCreate(batch, record, password, createExistingFilter(record));
  }

  Filter createExistingFilter(StoredRecord record) {
    return Filter.eq(Collection.ID, record.getId());
  }

  StoredRecord toRecord(WriteBatch batch) {
    return new RecordInput(getStore().getBackend(), batch, transforms).toRecord(values);
  }
}
