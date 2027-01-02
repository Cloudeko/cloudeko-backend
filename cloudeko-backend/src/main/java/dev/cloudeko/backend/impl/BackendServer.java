package dev.cloudeko.backend.impl;

import com.google.crypto.tink.Aead;
import dev.cloudeko.backend.BackendServiceOptions;
import dev.cloudeko.backend.IdentityOptions;
import dev.cloudeko.backend.access.internal.IamServer;
import dev.cloudeko.backend.access.internal.KeyClient;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.impl.AccountAdministrationImpl;
import dev.cloudeko.backend.account.impl.AccountServiceImpl;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.account.internal.SecretCipher;
import dev.cloudeko.backend.collection.impl.CollectionCatalogImpl;
import dev.cloudeko.backend.collection.internal.MutableCollectionCatalog;
import dev.cloudeko.backend.connection.impl.ConnectionServiceImpl;
import dev.cloudeko.backend.connection.internal.ConnectionService;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.migration.impl.CollectionServiceImpl;
import dev.cloudeko.backend.migration.internal.CollectionService;
import dev.cloudeko.backend.openid.impl.AuthorizationCodeServiceImpl;
import dev.cloudeko.backend.openid.impl.ClientApplicationServiceImpl;
import dev.cloudeko.backend.openid.impl.DeviceAuthorizationServiceImpl;
import dev.cloudeko.backend.openid.impl.OpenIdProvider;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.openid.internal.DeviceAuthorizationService;
import dev.cloudeko.backend.permission.impl.BindingServiceImpl;
import dev.cloudeko.backend.permission.impl.PermissionServiceImpl;
import dev.cloudeko.backend.permission.impl.RoleServiceImpl;
import dev.cloudeko.backend.permission.internal.PermissionService;
import dev.cloudeko.backend.record.impl.RecordServiceImpl;
import dev.cloudeko.backend.record.impl.StoreCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import dev.cloudeko.backend.signin.impl.AccessTokenServiceImpl;
import dev.cloudeko.backend.signin.impl.FlowServiceImpl;
import dev.cloudeko.backend.signin.impl.SignInServiceImpl;
import dev.cloudeko.backend.signin.impl.TokenServiceImpl;
import dev.cloudeko.backend.signin.impl.TransactionTokenServiceImpl;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.SignInService;
import dev.cloudeko.backend.signin.internal.TransactionTokenService;
import dev.cloudeko.backend.trigger.impl.TriggerServiceImpl;
import dev.cloudeko.data.Database;
import dev.cloudeko.data.protobuf.ProtobufExtension;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.FileSystem;
import io.vertx.core.file.FileSystemException;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerOptions;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.HostAndPort;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.server.GrpcServer;
import io.vertx.grpc.server.GrpcServerOptions;
import io.vertx.sqlclient.Pool;
import java.net.SocketException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.InstantSource;

class BackendServer {
  private static final long MAX_REQUEST_BYTES = 10L * 1024 * 1024;
  private static final Duration EXPIRY_PERIOD = Duration.ofMinutes(1);
  private static final int MAX_URL_BYTES = 16 * 1024;

  private final Context context;
  private final BackendServiceOptions options;
  private final IamServer iam;
  private final CollectionService collections;
  private final HttpServer socketServer;
  private final HttpServer addressServer;

  BackendServer(Context context, BackendServiceOptions options, SqlDatabase sqlDatabase, Pool pool, IamServer iam,
      Aead rootKey) {
    this.context = context;
    this.options = options;
    this.iam = iam;
    Vertx vertx = context.owner();
    InstantSource clock = Clock.systemUTC();
    MutableCollectionCatalog catalog = new CollectionCatalogImpl(sqlDatabase);
    Database database = Database.builder(pool, sqlDatabase.createDriver()).extension(new ProtobufExtension()).build();
    SessionClient sessions = iam.getSessionClient();
    AccountService accounts = new AccountServiceImpl(database, catalog);
    AccountAdministration administration = new AccountAdministrationImpl(iam, accounts);
    PermissionService permissions = new PermissionServiceImpl(iam.getAccessClient(), database, sqlDatabase, catalog, clock);
    AccessTokenService accessTokens = new AccessTokenServiceImpl(sessions, accounts);
    StoreCatalog stores = new StoreCatalog(database, sqlDatabase, catalog, permissions, iam.getBindingClient(), administration);
    RecordService records = new RecordServiceImpl(vertx, clock, stores, iam.getAccessClient(), sessions, accessTokens,
        EXPIRY_PERIOD);
    collections = new CollectionServiceImpl(vertx, pool, sqlDatabase, database, catalog, iam.getBindingClient());
    IdentityOptions identity = options.getIdentity();
    TokenServiceImpl tokens = new TokenServiceImpl(iam.getKeyClient(), clock, identity.getIssuer());
    TransactionTokenService transactionTokens = new TransactionTokenServiceImpl(tokens, accessTokens, clock,
        identity.getIssuer());
    FlowServiceImpl flows = new FlowServiceImpl(database, rootKey, clock, iam, accounts, accessTokens,
        identity.getIssuer(),
        !identity.getProviders().isEmpty());
    SignInService signIns = new SignInServiceImpl(database, clock, flows, sessions, accessTokens);
    ClientApplicationService clients = new ClientApplicationServiceImpl(database);
    ConnectionService connections = new ConnectionServiceImpl(vertx);
    GrpcServer grpcServer = GrpcServer.server(vertx, new GrpcServerOptions().setMaxMessageSize(MAX_REQUEST_BYTES))
        .addService(new RecordGrpcService(records, connections))
        .addService(new TriggerGrpcService(new TriggerServiceImpl(vertx, database, catalog)))
        .addService(new AccessGrpcService(new RoleServiceImpl(vertx, iam, permissions, catalog), new BindingServiceImpl(vertx,
            iam, permissions, accounts, catalog, database, clock)))
        .addService(new AccountGrpcService(records, catalog, administration, clients))
        .addService(new AuthenticationGrpcService(flows, accessTokens, transactionTokens))
        .addService(new CollectionGrpcService(collections));
    socketServer = vertx.createHttpServer().requestHandler(new AuthenticationHandler(connections, accessTokens,
        transactionTokens, grpcServer));
    AuthorizationCodeService codes = new AuthorizationCodeServiceImpl(database, clock, identity.getIssuer());
    DeviceAuthorizationService devices = new DeviceAuthorizationServiceImpl(database, sessions, new SecretCipher(rootKey),
        clock, identity.getIssuer());
    OpenIdProvider openId = new OpenIdProvider(signIns, accounts, sessions, accessTokens, iam.getKeyClient(), tokens,
        clients, codes, devices, clock, identity.getIssuer(), identity.getLoginUrl());
    addressServer = vertx.createHttpServer(new HttpServerOptions().setMaxInitialLineLength(MAX_URL_BYTES)).requestHandler(
        openId.createRouter(vertx));
  }

  Future<?> start() {
    return collections.start()
        .compose(_ -> checkRootKey())
        .compose(_ -> listenOnAddress())
        .compose(_ -> listenOnSocket());
  }

  Future<Void> close() {
    return addressServer.close().eventually(socketServer::close);
  }

  private Future<Void> checkRootKey() {
    return iam.getKeyClient().sign(KeyClient.TOKENS, "JWT", new JsonObject()).<Void> mapEmpty()
        .recover(failure -> Future.failedFuture(failure instanceof InvalidStatusException
            ? new FileSystemException("Root key file '" + Path.of(options.getDataDirectory(), "root-key.json")
                + "' cannot decrypt the keys in the database. Restore the file that the database was created"
                + " with.", failure)
            : failure));
  }

  private Future<?> listenOnSocket() {
    FileSystem files = context.owner().fileSystem();
    return files.exists(options.getSocket())
        .compose(hasSocket -> hasSocket ? files.delete(options.getSocket()) : Future.succeededFuture())
        .compose(_ -> socketServer.listen(SocketAddress.domainSocketAddress(options.getSocket())))
        .recover(failure -> Future.failedFuture(new SocketException("Socket '" + options.getSocket()
            + "' cannot be opened: " + failure.getMessage()).initCause(failure)));
  }

  private Future<?> listenOnAddress() {
    HostAndPort address = HostAndPort.parseAuthority(options.getListen(), -1);
    return addressServer.listen(address.port(), address.host()).recover(failure -> Future.failedFuture(
        new SocketException("Address '" + options.getListen() + "' cannot be opened:"
            + " " + failure.getMessage()).initCause(
                failure)));
  }
}
