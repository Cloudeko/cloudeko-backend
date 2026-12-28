package dev.cloudeko.backend.permission.impl;

import com.google.protobuf.Message;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.ParentOptions;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.data.Database;
import dev.cloudeko.data.Table;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Instant;
import java.util.Set;

/**
 * The resources on which an account has a permission through a role. Everything under them has the permission as well,
 * but only the database knows what this is, so the filters look it up there.
 */
record AllowedResources(Set<ResourceName> resources, Database database, SqlDatabase sqlDatabase,
    CollectionCatalog catalog, Instant time) {

  private static final int MAX_RECORDS = 10_000;

  Future<Filter> createRecordFilter(Collection collection) {
    Filter recordFilter = sqlDatabase.createInFilter(Collection.ID,
        resources.stream().filter(resource -> resource.collection().equals(
            collection.getName())).map(ResourceName::id).toList());
    ParentOptions parent = collection.options().getParent();
    return collection.options().hasParent()
        ? createReferenceFilter(parent.getField(), catalog.getCollection(parent.getCollection())).map(
            children -> Filter.or(recordFilter, children))
        : Future.succeededFuture(recordFilter);
  }

  Future<Filter> createReferenceFilter(String field, Collection target) {
    Table<Message> table = new RecordBackend(target, database).getUnexpiredTable(time);
    return createRecordFilter(target)
        .compose(filter -> table.list(table.query().columns(Collection.ID).where(filter).limit(MAX_RECORDS + 1L)))
        .compose(records -> records.size() > MAX_RECORDS
            ? Future.failedFuture(new StatusException(GrpcStatus.RESOURCE_EXHAUSTED, "The account has the permission on"
                + " more than " + MAX_RECORDS + " records of '" + target.getName() + "'. List the records of one of them."))
            : Future
                .succeededFuture(
                    sqlDatabase.createInFilter(field, records.stream().map(record -> new StoredRecord(target, record)
                        .getId()).toList())));
  }
}
