package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Descriptors.FieldDescriptor;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.Reference;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.data.DuplicateKeyException;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

class RecordStore {

  private final RecordBackend records;
  private final StoreCatalog stores;

  RecordStore(RecordBackend records, StoreCatalog stores) {
    this.records = records;
    this.stores = stores;
  }

  Collection getCollection() {
    return records.getCollection();
  }

  String getName() {
    return getCollection().getName();
  }

  RecordBackend getBackend() {
    return records;
  }

  StoreCatalog getStores() {
    return stores;
  }

  WriteAccess createWriteAccess(WriteBatch batch) {
    return new WriteAccess(this, batch);
  }

  boolean hasAccess() {
    return false;
  }

  StoredRecord withDefaults(StoredRecord values) {
    if (!values.getId().isEmpty()) {
      checkId(values.getId());
      return values;
    }
    String id = createId();
    if (id.length() > getCollection().getMaxIdLength()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'id' of '" + getName() + "' is required, because it is"
          + " too short for a generated id.");
    }
    return values.withValue(Collection.ID, id);
  }

  Future<Void> prepareCreate(WriteBatch batch, StoredRecord record, String password, Filter existingFilter) {
    return Future.succeededFuture();
  }

  Future<Void> deleteUnusedAccess(String id, Instant time) {
    return Future.succeededFuture();
  }

  String createId() {
    return UUID.randomUUID().toString();
  }

  void checkId(String id) {
  }

  Future<Void> checkParent(WriteBatch batch, StoredRecord record) {
    return Future.succeededFuture();
  }

  Future<StoredRecord> create(WriteBatch batch, StoredRecord record) {
    WriteAccess access = createWriteAccess(batch);
    return access.createNewRecordFilter(record, Rule.Action.CREATE).compose(rule -> checkParent(batch, record)
        .compose(_ -> deleteExpired(batch, record))
        .compose(_ -> insert(batch, record))
        .compose(newRecord -> access.checkRules(rule, Rule.Action.CREATE, List.of(newRecord)).map(newRecord)));
  }

  Future<Optional<StoredRecord>> createIfAbsent(WriteBatch batch, StoredRecord record) {
    int size = batch.getChanges().size();
    return stores.getDatabase().transaction(_ -> create(batch, record)).map(Optional::of).recover(failure -> {
      batch.removeChangesFrom(size);
      return failure instanceof DuplicateKeyException
          ? Future.succeededFuture(Optional.empty())
          : Future.failedFuture(failure);
    });
  }

  Future<List<StoredRecord>> updateWithRules(WriteBatch batch, List<StoredRecord> storedRecords, ChangeSet changes) {
    Set<String> fields = getCollection().getRules(Rule.Action.UPDATE).stream().flatMap(rule -> rule.getFields().stream())
        .collect(Collectors.toUnmodifiableSet());
    if (fields.stream().noneMatch(field -> isChanged(field, changes))) {
      return update(batch, storedRecords, changes);
    }
    WriteAccess access = createWriteAccess(batch);
    Map<List<Object>, List<StoredRecord>> groups = storedRecords.stream().map(changes::applyTo).collect(Collectors.groupingBy(
        record -> fields.stream().map(record::getValue).toList()));
    List<List<StoredRecord>> records = List.copyOf(groups.values());
    return Future.all(records.stream().map(group -> access.createRecordFilter(group.getFirst(), Rule.Action.UPDATE)).toList())
        .compose(rules -> update(batch, storedRecords, changes).compose(newRecords -> Future.all(IntStream.range(0, records
            .size()).mapToObj(i -> access.checkRules(rules.resultAt(i), Rule.Action.UPDATE, records.get(i)))
            .toList()).map(newRecords)));
  }

  private boolean isChanged(String field, ChangeSet changes) {
    FieldDescriptor descriptor = getCollection().entityPrototype().getDescriptorForType().findFieldByName(field);
    return changes.hasField(field) || !field.equals(Collection.ID) && !records.isWritable(descriptor);
  }

  Future<StoredRecord> insert(WriteBatch batch, StoredRecord record) {
    return records.insert(record.withValue(Collection.ETAG, records.createEtag()).entity()).map(records::toStoredRecord)
        .onSuccess(
            newRecord -> batch.addChange(new RecordChange.Creation(newRecord)));
  }

  Future<List<StoredRecord>> update(WriteBatch batch, List<StoredRecord> storedRecords, ChangeSet changes) {
    if (storedRecords.isEmpty()) {
      return Future.succeededFuture(storedRecords);
    }
    storedRecords.forEach(changes::checkRange);
    changes.set(Collection.ETAG, records.createEtag());
    return records.returning(changes.addTo(records.update()).where(createIdFilter(getIds(storedRecords)))).map(entities -> {
      Map<String, StoredRecord> recordsById = entities.stream().map(records::toStoredRecord).collect(Collectors.toMap(
          StoredRecord::getId, Function.identity()));
      return storedRecords.stream().map(record -> recordsById.get(record.getId())).toList();
    }).onSuccess(newRecords -> IntStream.range(0, storedRecords.size())
        .forEach(i -> batch.addChange(new RecordChange.Update(storedRecords
            .get(i), newRecords.get(i)))));
  }

  Future<Void> delete(WriteBatch batch, List<StoredRecord> storedRecords) {
    List<StoredRecord> deletions = storedRecords.stream().filter(record -> batch.addDeletion(record.getResourceName()))
        .toList();
    if (deletions.isEmpty()) {
      return Future.succeededFuture();
    }
    Future<Void> work = Future.succeededFuture();
    for (Reference reference : stores.getCollections().getReferences(getName())) {
      Filter referenceFilter = Filter.or(deletions.stream().map(reference::createFilter).toArray(Filter[]::new));
      work = work.compose(_ -> stores.getStore(reference.collection()).deleteReference(batch, reference, referenceFilter));
    }
    return work.compose(_ -> deleteEntities(batch, deletions));
  }

  private Future<Void> deleteReference(WriteBatch batch, Reference reference, Filter referenceFilter) {
    return switch (reference.deletion()) {
      case REJECT -> Future.succeededFuture();
      case CASCADE -> deleteByFilter(batch, referenceFilter);
      case UNSET -> {
        ChangeSet changes = new ChangeSet();
        reference.fields().forEach(changes::unset);
        yield records.lockRecords(records.query().where(referenceFilter))
            .compose(storedRecords -> update(batch, storedRecords, changes))
            .mapEmpty();
      }
    };
  }

  Future<Void> deleteEntities(WriteBatch batch, List<StoredRecord> storedRecords) {
    return records.execute(records.delete().where(createIdFilter(getIds(storedRecords))))
        .onSuccess(_ -> storedRecords.forEach(record -> batch.addChange(
            new RecordChange.Deletion(record))))
        .mapEmpty();
  }

  Future<Void> deleteByFilter(WriteBatch batch, Filter filter) {
    return records.lockRecords(records.query().where(filter)).compose(storedRecords -> delete(batch, storedRecords));
  }

  private Future<Void> deleteExpired(WriteBatch batch, StoredRecord record) {
    if (getCollection().options().getExpireField().isEmpty()) {
      return Future.succeededFuture();
    }
    Stream<List<String>> keys = Stream.concat(Stream.of(List.of(Collection.ID)), getCollection().getUniqueFields().stream());
    Filter conflicts = Filter.or(keys.map(record::createFilter).toArray(Filter[]::new));
    return deleteByFilter(batch, Filter.and(records.createExpiredFilter(batch.getTime()), conflicts));
  }

  Filter createIdFilter(List<String> ids) {
    return stores.getSqlDatabase().createInFilter(Collection.ID, ids);
  }

  List<String> getIds(List<StoredRecord> storedRecords) {
    return storedRecords.stream().map(StoredRecord::getId).toList();
  }
}
