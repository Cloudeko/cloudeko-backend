package dev.cloudeko.backend.tests.record;

import dev.cloudeko.backend.access.internal.IamServer;
import dev.cloudeko.backend.account.impl.AccountAdministrationImpl;
import dev.cloudeko.backend.account.impl.AccountServiceImpl;
import dev.cloudeko.backend.account.impl.SessionServiceImpl;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.collection.impl.CollectionCatalogImpl;
import dev.cloudeko.backend.collection.internal.MutableCollectionCatalog;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.migration.impl.CollectionServiceImpl;
import dev.cloudeko.backend.migration.internal.CollectionService;
import dev.cloudeko.backend.permission.impl.BindingServiceImpl;
import dev.cloudeko.backend.permission.impl.PermissionServiceImpl;
import dev.cloudeko.backend.permission.impl.RoleServiceImpl;
import dev.cloudeko.backend.permission.internal.BindingService;
import dev.cloudeko.backend.permission.internal.PermissionService;
import dev.cloudeko.backend.permission.internal.RoleService;
import dev.cloudeko.backend.record.impl.RecordServiceImpl;
import dev.cloudeko.backend.record.impl.StoreCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import dev.cloudeko.backend.signin.impl.AccessTokenServiceImpl;
import dev.cloudeko.backend.trigger.impl.TriggerServiceImpl;
import dev.cloudeko.backend.trigger.internal.TriggerService;
import dev.cloudeko.data.Database;
import dev.cloudeko.data.protobuf.ProtobufExtension;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.sqlclient.Pool;
import java.time.Duration;
import java.time.InstantSource;
import java.time.ZoneOffset;

public class TestBackend {

  public final Database database;
  public final MutableCollectionCatalog catalog;
  public final SessionService sessions;
  public final AccountService accounts;
  public final RecordService records;
  public final PermissionService permissions;
  public final RoleService roles;
  public final BindingService bindings;
  public final AccessTokenServiceImpl accessTokens;
  public final AccountAdministration administration;
  public final TriggerService triggers;
  public final CollectionService collections;

  public TestBackend(Vertx vertx, Pool pool, SqlDatabase sqlDatabase, IamServer iam, InstantSource clock,
      Duration expiryPeriod) {
    database = Database.builder(pool, sqlDatabase.createDriver()).extension(new ProtobufExtension()).clock(clock.withZone(
        ZoneOffset.UTC)).build();
    catalog = new CollectionCatalogImpl(sqlDatabase);
    sessions = new SessionServiceImpl(vertx, database, iam.getAccountClient(), clock, expiryPeriod);
    accounts = new AccountServiceImpl(database, catalog);
    administration = new AccountAdministrationImpl(iam, accounts, sessions);
    permissions = new PermissionServiceImpl(iam.getAccessClient(), database, sqlDatabase, catalog, clock);
    roles = new RoleServiceImpl(vertx, iam, permissions, catalog);
    bindings = new BindingServiceImpl(vertx, iam, permissions, accounts, catalog, database, clock);
    accessTokens = new AccessTokenServiceImpl(iam.getAccountClient(), accounts, sessions);
    records = new RecordServiceImpl(vertx, clock, new StoreCatalog(database, sqlDatabase, catalog, permissions, iam
        .getBindingClient(), administration), iam.getAccessClient(), sessions, accessTokens, expiryPeriod);
    triggers = new TriggerServiceImpl(vertx, database, catalog);
    collections = new CollectionServiceImpl(vertx, pool, sqlDatabase, database, catalog, iam.getBindingClient());
  }

  public Future<Void> start() {
    return collections.start();
  }
}
