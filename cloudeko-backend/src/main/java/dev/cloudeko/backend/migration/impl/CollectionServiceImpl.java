package dev.cloudeko.backend.migration.impl;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.CollectionSource;
import dev.cloudeko.backend.collection.internal.MutableCollectionCatalog;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.ServiceCatalog;
import dev.cloudeko.backend.collection.internal.ServiceSource;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.database.internal.StatementSequence;
import dev.cloudeko.backend.database.internal.TableScript;
import dev.cloudeko.backend.migration.internal.CollectionService;
import dev.cloudeko.backend.permission.internal.BindingService;
import dev.cloudeko.backend.storage.internal.CollectionVersionBackend;
import dev.cloudeko.backend.storage.v1.CollectionVersionEntity;
import dev.cloudeko.backend.storage.v1.ServiceDefinition;
import dev.cloudeko.data.Database;
import dev.cloudeko.schema.Schema;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.eventbus.DeliveryOptions;
import io.vertx.core.json.JsonArray;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.SqlConnection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class CollectionServiceImpl implements CollectionService {

  private static final String LOCK = "cloudeko-backend.collections";
  private static final long LOCK_TIMEOUT_MILLIS = 60_000;

  private final Vertx vertx;
  private final Pool pool;
  private final SqlDatabase database;
  private final MutableCollectionCatalog catalog;
  private final BindingClient bindings;
  private final Database tables;
  private final CollectionVersionBackend versions;
  private final ObjectMapper mapper = new ObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_EMPTY)
      .configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false);

  public CollectionServiceImpl(Vertx vertx, Pool pool, SqlDatabase database, Database tables,
      MutableCollectionCatalog catalog,
      BindingClient bindings) {
    this.vertx = vertx;
    this.pool = pool;
    this.database = database;
    this.catalog = catalog;
    this.bindings = bindings;
    this.tables = tables;
    this.versions = new CollectionVersionBackend(tables);
  }

  @Override
  public Future<Void> start() {
    return versions.listServices()
        .compose(services -> Future.join(services.stream().map(this::loadCatalog).toList()))
        .mapEmpty();
  }

  @Override
  public Future<Void> save(String service, List<dev.cloudeko.backend.api.v1.Collection> collections) {
    Set<String> names = new HashSet<>();
    collections.stream().filter(collection -> !names.add(collection.getName())).findFirst().ifPresent(collection -> {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '" + collection.getName() + "' is given twice.");
    });
    return changeCollections(service, source -> source.withCollections(collections));
  }

  @Override
  public Future<Void> delete(String service, String name) {
    return changeCollections(service, source -> {
      ServiceSource nextSource = source.withoutCollection(name);
      catalog.checkUnused(name);
      return nextSource;
    });
  }

  @Override
  public dev.cloudeko.backend.api.v1.Collection get(String name) {
    return list().stream().filter(collection -> collection.getName().equals(name)).findFirst().orElseThrow(
        () -> new StatusException(GrpcStatus.NOT_FOUND, "Collection '" + name + "' does not exist."));
  }

  @Override
  public List<dev.cloudeko.backend.api.v1.Collection> list() {
    return catalog.getSources().stream().map(CollectionSource::collection).sorted(Comparator.comparing(
        dev.cloudeko.backend.api.v1.Collection::getName)).toList();
  }

  private Future<Void> changeCollections(String service, UnaryOperator<ServiceSource> change) {
    return vertx.sharedData().withLocalLock(LOCK, LOCK_TIMEOUT_MILLIS, () -> pool.withConnection(connection -> {
      StatementSequence statements = new StatementSequence(connection);
      return statements.execute(database.getLockStatements()).compose(_ -> resumeLastRun(connection, service)
          .compose(_ -> {
            ServiceSource source = change.apply(catalog.getService(service).source());
            return vertx.executeBlocking(() -> catalog.compile(service, source));
          })
          .compose(next -> migrate(connection, next))
          .eventually(() -> statements.execute(database.getUnlockStatements())));
    }));
  }

  private Future<Void> migrate(SqlConnection connection, ServiceCatalog next) {
    ServiceCatalog current = catalog.getService(next.service());
    if (next.source().equals(current.source())) {
      return Future.succeededFuture();
    }
    catalog.checkReferences(next);
    CollectionMigration migration = new CollectionMigration(current, next, database.getDialect());
    return checkNoAccounts(catalog.withService(next))
        .compose(_ -> migration.checkRecords(connection))
        .map(_ -> database.toTableScript(migration.createStatements()))
        .compose(script -> startRun(connection, next, script))
        .compose(_ -> publishCatalog(current, next));
  }

  private Future<Void> checkNoAccounts(CollectionCatalog nextCatalog) {
    Optional<Collection> collection = catalog.findAccountCollection();
    if (collection.isEmpty() || nextCatalog.findAccountCollection().isPresent()) {
      return Future.succeededFuture();
    }
    RecordBackend accounts = new RecordBackend(collection.get(), tables);
    return accounts.exists(accounts.query()).compose(hasAccounts -> hasAccounts
        ? Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, "The change removes '" + collection.get()
            .getName() + "', which has the accounts. Delete them first."))
        : Future.succeededFuture());
  }

  private Future<Void> publishCatalog(ServiceCatalog current, ServiceCatalog next) {
    Set<String> currentNames = getResourceNames(current);
    Set<String> nextNames = getResourceNames(next);
    List<String> changedNames = Stream
        .concat(currentNames.stream().filter(name -> !nextNames.contains(name)), nextNames.stream().filter(
            name -> !currentNames.contains(name)))
        .toList();
    return vertx.sharedData().withLocalLock(BindingService.LOCK, BindingService.LOCK_TIMEOUT_MILLIS, () -> Future.join(
        changedNames.stream().map(name -> bindings.listByCollection(name).compose(bindings::delete)).toList()).<Void> mapEmpty()
        .onSuccess(_ -> {
          catalog.setService(next);
          vertx.eventBus().publish(catalog.getAddress(), new JsonArray(List.copyOf(next.getChangedCollectionNames(current))),
              new DeliveryOptions().setLocalOnly(true));
        }));
  }

  private Set<String> getResourceNames(ServiceCatalog service) {
    return service.collectionsByName().values().stream().filter(Collection::isResource).map(Collection::getName).collect(
        Collectors.toUnmodifiableSet());
  }

  private Future<Void> startRun(SqlConnection connection, ServiceCatalog next, TableScript script) {
    CollectionVersionEntity.Builder version = CollectionVersionEntity.newBuilder()
        .setService(next.service())
        .setDefinition(next.source().toDefinition().toByteString())
        .setStatementTotal(script.statements().size());
    return vertx.executeBlocking(() -> mapper.writeValueAsString(next.tables()))
        .compose(tables -> versions.findLast(next.service()).compose(last -> createRun(connection, version
            .setTables(tables)
            .setVersion(last.map(CollectionVersionEntity::getVersion).orElse(0) + 1)
            .build(), script).start()));
  }

  private Future<Void> resumeLastRun(SqlConnection connection, String service) {
    return versions.findLast(service).compose(last -> last.isEmpty() || last.get().getStatementCount() == last.get()
        .getStatementTotal()
            ? Future.succeededFuture()
            : toCatalog(last.get())
                .compose(next -> createRun(connection, last.get(), database.toTableScript(new CollectionMigration(
                    catalog.getService(service), next, database.getDialect()).createStatements())).resume())
                .compose(_ -> loadCatalog(
                    service)));
  }

  private MigrationRun createRun(SqlConnection connection, CollectionVersionEntity version, TableScript script) {
    return database.hasTransactionalTables()
        ? new AtomicMigrationRun(connection, version, script, database, versions)
        : new ResumableMigrationRun(connection, version, script, versions);
  }

  private Future<Void> loadCatalog(String service) {
    return versions.findLastComplete(service).compose(version -> version.isEmpty()
        ? Future.succeededFuture()
        : toCatalog(version.get()).onSuccess(catalog::setService).mapEmpty());
  }

  private Future<ServiceCatalog> toCatalog(CollectionVersionEntity version) {
    return vertx.executeBlocking(() -> catalog.compile(version.getService(), ServiceSource.create(ServiceDefinition.parseFrom(
        version.getDefinition()))).withTables(mapper.readValue(version.getTables(), Schema.class)));
  }
}
