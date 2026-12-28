package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Message;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.data.Table;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.time.Instant;
import java.util.List;

/**
 * The records that have something outside of their table: the bindings of a resource, or the credentials of an account.
 * It is prepared before a record is created, and cleared after the record is deleted. If the backend stops in between,
 * the rest gives nobody access, and the next record with the same id does not get it.
 */
abstract class AccessStore extends RecordStore {

  AccessStore(RecordBackend records, StoreCatalog stores) {
    super(records, stores);
  }

  abstract Future<Void> deleteAccess(String id);

  abstract Future<Void> createAccess(StoredRecord record, String password);

  @Override
  boolean hasAccess() {
    return true;
  }

  @Override
  void checkId(String id) {
    new ResourceName(getName(), id).checkValid();
  }

  @Override
  Future<Void> prepareCreate(WriteBatch batch, StoredRecord record, String password, Filter existingFilter) {
    Table<Message> table = getBackend().getUnexpiredTable(batch.getTime());
    return table.exists(table.query().where(existingFilter)).compose(isPresent -> {
      if (isPresent) {
        return Future.succeededFuture();
      }
      batch.addPreparedAccess(record.getResourceName());
      return createAccess(record, password);
    });
  }

  @Override
  Future<Void> deleteUnusedAccess(String id, Instant time) {
    return getBackend().findUnexpired(id, time)
        .compose(entity -> entity.isPresent() ? Future.succeededFuture() : deleteAccess(id));
  }

  @Override
  Future<StoredRecord> insert(WriteBatch batch, StoredRecord record) {
    return super.insert(batch, record).compose(newRecord -> {
      batch.addCreation(newRecord.getResourceName());
      return Future.succeededFuture(newRecord);
    });
  }

  @Override
  Future<Void> deleteEntities(WriteBatch batch, List<StoredRecord> storedRecords) {
    return super.deleteEntities(batch, storedRecords)
        .onSuccess(_ -> storedRecords.forEach(record -> batch.addUnusedAccess(record.getResourceName())));
  }
}
