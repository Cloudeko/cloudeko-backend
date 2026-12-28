package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Any;
import com.google.protobuf.Message;
import dev.cloudeko.backend.access.internal.AccessClient;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.api.v1.CheckPermissionsRequest;
import dev.cloudeko.backend.api.v1.ListRecordsRequest;
import dev.cloudeko.backend.api.v1.ListRecordsResponse;
import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.collection.internal.Decision;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.backend.connection.internal.ServiceName;
import dev.cloudeko.backend.record.internal.RecordService;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.data.Database;
import dev.cloudeko.data.Table;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.Set;

public class RecordServiceImpl implements RecordService {

  private static final System.Logger LOGGER = System.getLogger(RecordServiceImpl.class.getName());
  private static final int MAX_WRITES = 1_000;

  private final Vertx vertx;
  private final InstantSource clock;
  private final StoreCatalog stores;
  private final AccessClient access;
  private final SessionService sessions;
  private final AccessTokenService accessTokens;
  private final StatusTranslation statuses;
  private final RecordTransaction transaction;
  private Future<Void> expiry = Future.succeededFuture();

  public RecordServiceImpl(Vertx vertx, InstantSource clock, StoreCatalog stores, AccessClient access, SessionService sessions,
      AccessTokenService accessTokens, Duration expiryPeriod) {
    this.vertx = vertx;
    this.clock = clock;
    this.stores = stores;
    this.access = access;
    this.sessions = sessions;
    this.accessTokens = accessTokens;
    this.statuses = new StatusTranslation(stores.getSqlDatabase());
    this.transaction = new RecordTransaction(vertx, stores, access, statuses, clock);
    vertx.setPeriodic(expiryPeriod.toMillis(), _ -> {
      if (expiry.isComplete()) {
        expiry = deleteExpired().onFailure(failure -> LOGGER.log(Level.WARNING, "The expired records cannot be deleted.",
            failure));
      }
    });
  }

  @Override
  public Future<Any> get(User user, String collection, String id) {
    return getStoredRecord(user, collection, id, Rule.Action.VIEW).map(record -> stores.getStore(collection).getBackend().write(
        record));
  }

  @Override
  public Future<StoredRecord> getStoredRecord(User user, String collection, String id, Rule.Action action) {
    return statuses
        .translateFailures(() -> getRecord(collection, id, Decision.EVERY_RECORD).compose(record -> stores.getPermissions()
            .createRecordFilter(user, record, action)
            .compose(rule -> rule.equals(Decision.EVERY_RECORD)
                ? Future.succeededFuture(record)
                : getRecord(collection, id, rule))));
  }

  @Override
  public Future<ListRecordsResponse> list(User user, ListRecordsRequest request) {
    return statuses.translateFailures(() -> {
      if (request.getPageSize() < 1 || request.getPageSize() > Database.MAX_PAGE_SIZE) {
        throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'page_size' must be from 1 to "
            + Database.MAX_PAGE_SIZE + ".");
      }
      RecordBackend records = stores.getStore(request.getQuery().getCollection()).getBackend();
      return createQuery(user, request.getQuery()).compose(query -> query.listPage(request.getOrderBy(), request.getPageSize(),
          request.getPageToken())).map(page -> ListRecordsResponse.newBuilder()
              .addAllRecords(page.items().stream().map(
                  records::write).toList())
              .setNextPageToken(page.nextPageToken()).build());
    });
  }

  @Override
  public Future<Long> count(User user, Query query) {
    return statuses.translateFailures(() -> createQuery(user, query).compose(RecordQuery::count));
  }

  @Override
  public CollectionStream<WatchRecordsResponse> watch(User user, Query query) {
    Collection collection = stores.getCollections().getCollection(query.getCollection());
    String session = user.principal().getString("sid");
    return session == null
        ? new Watch(vertx, stores.getCollections(), collection, statuses, () -> createQuery(user, query), List.of())
        : new Watch(vertx, stores.getCollections(), collection, statuses,
            () -> accessTokens.getSession(session).compose(_ -> createQuery(user, query)),
            List.of(access.getAddress(), sessions.getAddress(session)));
  }

  @Override
  public Future<List<String>> listPermissions(User user, CheckPermissionsRequest request) {
    return statuses.translateFailures(() -> {
      Set<String> names = stores.getCollections().getPermissions();
      List<String> permissions = request.getPermissionsCount() == 0
          ? names.stream().sorted().toList()
          : request.getPermissionsList().stream().distinct().toList();
      permissions.stream().filter(permission -> !names.contains(permission)).findFirst().ifPresent(permission -> {
        throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Permission '" + permission + "' does not exist.");
      });
      Future<Set<ResourceName>> resources = request.getCollection().isEmpty() && request.getId().isEmpty()
          ? Future.succeededFuture(Set.of(ResourceName.INSTALLATION))
          : getRecord(request.getCollection(), request.getId(), Decision.EVERY_RECORD).map(StoredRecord::getResources);
      return resources.compose(recordResources -> stores.getPermissions().listPermissions(user, permissions,
          recordResources));
    });
  }

  @Override
  public Future<List<WriteResponse>> write(User user, List<Write> writes) {
    return statuses.translateFailures(() -> {
      if (writes.size() > MAX_WRITES) {
        throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'writes' has " + writes.size()
            + " writes, but a batch has at most " + MAX_WRITES + ".");
      }
      return transaction.execute(user, writes.stream().map(write -> RecordWrite.create(stores, write)).toList());
    });
  }

  private Future<Void> deleteExpired() {
    Future<Void> work = Future.succeededFuture();
    for (Collection collection : stores.getCollections().getCollections()) {
      if (!collection.options().getExpireField().isEmpty()) {
        work = work.compose(_ -> deleteExpired(collection));
      }
    }
    return work;
  }

  private Future<Void> deleteExpired(Collection collection) {
    RecordWrite write = new ExpiryWrite(stores.getStore(collection.getName()));
    return transaction.execute(new ServiceName(collection.service()).toUser(), List.of(write)).compose(responses -> responses
        .getFirst().getCount() < ExpiryWrite.MAX_RECORDS ? Future.succeededFuture() : deleteExpired(collection));
  }

  private Future<RecordQuery> createQuery(User user, Query query) {
    RecordStore store = stores.getStore(query.getCollection());
    return stores.getPermissions().createListFilter(user, store.getCollection(), Rule.Action.LIST, query.getFilter()).map(
        accessFilter -> new RecordQuery(store, clock, query.getFilter(), accessFilter));
  }

  private Future<StoredRecord> getRecord(String collection, String id, Filter rule) {
    RecordBackend records = stores.getStore(collection).getBackend();
    Table<Message> table = records.getUnexpiredTable(clock.instant());
    Filter byId = Filter.eq(Collection.ID, id);
    return table.first(table.query().where(rule.equals(Decision.EVERY_RECORD) ? byId : Filter.and(byId, rule))).map(
        entity -> entity.map(records::toStoredRecord)
            .orElseThrow(() -> new StatusException(GrpcStatus.NOT_FOUND, "Record '" + id
                + "' of '" + collection + "' does not exist.")));
  }
}
