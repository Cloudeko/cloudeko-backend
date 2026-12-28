package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonArray;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The records that match a query, followed by every change to them. The watch first lists the records in pages. After
 * each write, it reads the written records again and compares their etags with the ones that it sent before.
 */
class Watch extends CollectionStream<WatchRecordsResponse> {

  private static final int MAX_RECORDS = 10_000;
  private static final int PAGE_SIZE = 1_000;

  private final Collection collection;
  private final StatusTranslation statuses;
  private final Supplier<Future<RecordQuery>> queries;
  private final Map<String, String> etagsById = new HashMap<>();
  private final Set<String> changedIds = new LinkedHashSet<>();
  private final Set<String> unlistedIds = new HashSet<>();
  private RecordQuery query;
  private String pageToken = "";
  private boolean isQueryOutdated = true;
  private boolean isListing;
  private boolean isReadySent;

  Watch(Vertx vertx, CollectionCatalog catalog, Collection collection, StatusTranslation statuses,
      Supplier<Future<RecordQuery>> queries, List<String> addresses) {
    super(vertx, catalog, collection);
    this.collection = collection;
    this.statuses = statuses;
    this.queries = queries;
    this.<JsonArray> subscribe(catalog.getRecordAddress(collection.getName()), ids -> {
      ids.forEach(id -> changedIds.add((String) id));
      refresh();
    });
    addresses.forEach(address -> subscribe(address, _ -> {
      isQueryOutdated = true;
      refresh();
    }));
  }

  @Override
  protected Future<List<WatchRecordsResponse>> readMessages() {
    return statuses.translateFailures(this::readNext);
  }

  private Future<List<WatchRecordsResponse>> readNext() {
    if (isQueryOutdated) {
      isQueryOutdated = false;
      return queries.get().compose(this::startListing);
    }
    if (isListing) {
      return readPage();
    }
    return changedIds.isEmpty() ? Future.succeededFuture(List.of()) : readChangedRecords();
  }

  private Future<List<WatchRecordsResponse>> startListing(RecordQuery next) {
    query = next;
    pageToken = "";
    isListing = true;
    changedIds.clear();
    unlistedIds.clear();
    unlistedIds.addAll(etagsById.keySet());
    return readPage();
  }

  private Future<List<WatchRecordsResponse>> readPage() {
    return query.listPage(Collection.ID, PAGE_SIZE, pageToken).compose(page -> {
      pageToken = page.nextPageToken();
      isListing = !pageToken.isEmpty();
      page.items().forEach(record -> unlistedIds.remove(record.getId()));
      List<WatchRecordsResponse> changes = createChanges(page.items(), isListing ? Set.of() : unlistedIds);
      if (!isListing && !isReadySent) {
        isReadySent = true;
        changes.add(WatchRecordsResponse.newBuilder().setReady(Empty.getDefaultInstance()).build());
      }
      return changes.isEmpty() ? readNext() : Future.succeededFuture(changes);
    });
  }

  private Future<List<WatchRecordsResponse>> readChangedRecords() {
    List<String> ids = changedIds.stream().limit(PAGE_SIZE).toList();
    ids.forEach(changedIds::remove);
    return query.listByIds(ids).compose(records -> {
      Set<String> missingIds = new LinkedHashSet<>(ids);
      records.forEach(record -> missingIds.remove(record.getId()));
      List<WatchRecordsResponse> changes = createChanges(records, missingIds);
      return changes.isEmpty() ? readNext() : Future.succeededFuture(changes);
    });
  }

  private List<WatchRecordsResponse> createChanges(List<StoredRecord> records, Set<String> missingIds) {
    List<WatchRecordsResponse> changes = new ArrayList<>();
    for (StoredRecord record : records) {
      String etag = etagsById.put(record.getId(), record.getEtag());
      if (etag == null) {
        changes.add(WatchRecordsResponse.newBuilder().setAdded(query.store().getBackend().write(record)).build());
      } else if (!etag.equals(record.getEtag())) {
        changes.add(WatchRecordsResponse.newBuilder().setChanged(query.store().getBackend().write(record)).build());
      }
    }
    for (String id : missingIds) {
      if (etagsById.remove(id) != null) {
        changes.add(WatchRecordsResponse.newBuilder().setRemovedId(id).build());
      }
    }
    if (etagsById.size() > MAX_RECORDS) {
      throw new StatusException(GrpcStatus.RESOURCE_EXHAUSTED, "More than " + MAX_RECORDS + " records of '" + collection
          .getName() + "' match the watch. Narrow its filter.");
    }
    return changes;
  }
}
