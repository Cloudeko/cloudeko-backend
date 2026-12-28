package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Message;
import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.data.Table;
import dev.cloudeko.database.LockMode;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

class ResourceStore extends AccessStore {

  private final BindingClient bindings;

  ResourceStore(RecordBackend records, StoreCatalog stores, BindingClient bindings) {
    super(records, stores);
    this.bindings = bindings;
  }

  @Override
  Future<Void> createAccess(StoredRecord record, String password) {
    return deleteAccess(record.getId());
  }

  @Override
  Future<Void> deleteAccess(String id) {
    return bindings.listByResource(new ResourceName(getName(), id)).compose(bindings::delete);
  }

  @Override
  Future<Void> checkParent(WriteBatch batch, StoredRecord record) {
    ResourceName parent = record.getParent();
    if (parent.equals(ResourceName.INSTALLATION)) {
      return Future.succeededFuture();
    }
    Table<Message> parents = getStores().getStore(parent.collection()).getBackend().getUnexpiredTable(batch.getTime());
    return parents.first(parents.query().where(Filter.eq(Collection.ID, parent.id())).lock(LockMode.SHARE)).compose(
        entity -> entity.isPresent()
            ? Future.succeededFuture()
            : Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, "Record"
                + " '" + parent.id() + "' of '"
                + parent.collection() + "' does not exist, so it cannot be a parent.")));
  }

  @Override
  Future<List<StoredRecord>> update(WriteBatch batch, List<StoredRecord> storedRecords, ChangeSet changes) {
    storedRecords.stream().filter(record -> !changes.applyTo(record).getParent().equals(record.getParent())).findFirst()
        .ifPresent(
            record -> {
              throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Record '" + record.getId() + "' of '" + getName()
                  + "' cannot get another parent, because field"
                  + " '" + getCollection().options().getParent().getField() + "' cannot change.");
            });
    return super.update(batch, storedRecords, changes);
  }

  @Override
  Future<Void> deleteEntities(WriteBatch batch, List<StoredRecord> storedRecords) {
    return checkNoChildren(getIds(storedRecords)).compose(_ -> super.deleteEntities(batch, storedRecords));
  }

  private Future<Void> checkNoChildren(List<String> ids) {
    Future<Void> work = Future.succeededFuture();
    for (Collection child : getStores().getCollections().getChildCollections(getName())) {
      RecordBackend records = getStores().getStore(child.getName()).getBackend();
      Filter childFilter = getStores().getSqlDatabase().createInFilter(child.options().getParent().getField(), ids);
      work = work.compose(_ -> records.exists(records.query().where(childFilter))).compose(hasRecords -> hasRecords
          ? Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, "A record of '" + getName()
              + "' has records of '" + child.getName() + "' below it. Delete them first."))
          : Future.succeededFuture());
    }
    return work;
  }
}
