package dev.cloudeko.backend.access.impl;

import dev.cloudeko.backend.access.internal.AccessClient;
import dev.cloudeko.backend.access.internal.AccountClient;
import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.access.internal.IamServer;
import dev.cloudeko.backend.access.internal.KeyClient;
import dev.cloudeko.backend.access.internal.RoleClient;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.iam.Iam;
import dev.cloudeko.iam.IamOptions;
import dev.cloudeko.iam.access.v1.AccessGrpcClient;
import dev.cloudeko.iam.authentication.v1.AuthenticationGrpcClient;
import dev.cloudeko.iam.crypto.v1.CryptographyGrpcClient;
import dev.cloudeko.iam.schema.v1.Declaration;
import dev.cloudeko.iam.schema.v1.ReadDeclarationRequest;
import dev.cloudeko.iam.schema.v1.ReadDeclarationResponse;
import dev.cloudeko.iam.schema.v1.SchemaGrpcClient;
import dev.cloudeko.iam.schema.v1.WriteDeclarationRequest;
import dev.cloudeko.openfga.OpenFgaService;
import dev.cloudeko.openfga.OpenFgaServiceOptions;
import dev.cloudeko.openfga.openfga.v1.OpenFGAServiceGrpcClient;
import io.vertx.core.Context;
import io.vertx.core.Deployable;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.eventbus.EventBusGrpcClient;
import io.vertx.grpc.eventbus.EventBusGrpcServer;
import java.lang.System.Logger.Level;

public class IamServerImpl implements IamServer, Deployable {
  private static final System.Logger LOGGER = System.getLogger(IamServerImpl.class.getName());
  private static final long EXPIRY_PERIOD_MILLIS = 60_000;
  private final SqlDatabase database;
  private final IamOptions options;
  private EventBusGrpcServer server;
  private EventBusGrpcClient client;
  private Iam iam;
  private OpenFgaStore store;
  private SessionClientImpl sessions;

  public IamServerImpl(SqlDatabase database, IamOptions options) {
    this.database = database;
    this.options = options;
  }

  @Override
  public Future<?> deploy(Context context) {
    Vertx vertx = context.owner();
    Future<EventBusGrpcServer> serverStart = EventBusGrpcServer.server(vertx).onSuccess(instance -> server = instance);
    Future<EventBusGrpcClient> clientStart = EventBusGrpcClient.client(vertx).onSuccess(instance -> client = instance);
    return Future.join(serverStart, clientStart)
        .onSuccess(_ -> addServices(vertx))
        .compose(_ -> writeDeclaration(new AccessDeclaration().toMessage()))
        .compose(_ -> new KeyClientImpl(CryptographyGrpcClient.create(client)).create(AccessGrpcClient.create(client)))
        .compose(_ -> store.start());
  }

  @Override
  public Future<?> undeploy(Context context) {
    return client.close().eventually(server::close);
  }

  @Override
  public Iam getIam() {
    return iam;
  }

  @Override
  public AccessClient getAccessClient() {
    return new AccessClientImpl(store);
  }

  @Override
  public RoleClient getRoleClient() {
    return new RoleClientImpl(store);
  }

  @Override
  public BindingClient getBindingClient() {
    return new BindingClientImpl(store);
  }

  @Override
  public AccountClient getAccountClient() {
    return new AccountClientImpl(AuthenticationGrpcClient.create(client));
  }

  @Override
  public SessionClient getSessionClient() {
    return sessions;
  }

  @Override
  public ExchangeClient getExchangeClient() {
    return new ExchangeClientImpl(AuthenticationGrpcClient.create(client));
  }

  @Override
  public KeyClient getKeyClient() {
    return new KeyClientImpl(CryptographyGrpcClient.create(client));
  }

  private void addServices(Vertx vertx) {
    OpenFGAServiceGrpcClient openFga = OpenFGAServiceGrpcClient.create(client);
    server.addService(OpenFgaService.create(vertx, database.createPool(vertx), database.createDriver(),
        new OpenFgaServiceOptions().withListObjects(AccessClientImpl.MAX_LISTED_RESOURCES,
            AccessClientImpl.LIST_DEADLINE)));
    sessions = new SessionClientImpl(AuthenticationGrpcClient.create(client), vertx.eventBus());
    iam = Iam.iam(vertx, database.createPool(vertx), database.createDriver(), openFga, options).bind(server)
        .sessionEndHandler(sessions::handleEnd);
    store = new OpenFgaStore(openFga, vertx.eventBus());
    vertx.setPeriodic(EXPIRY_PERIOD_MILLIS, _ -> iam.purge().onFailure(failure -> LOGGER.log(Level.WARNING,
        "The expired sessions and factors of Cloudeko IAM cannot be deleted.", failure)));
  }

  private Future<Void> writeDeclaration(Declaration declaration) {
    return SchemaGrpcClient.create(client).readDeclaration(ReadDeclarationRequest.getDefaultInstance())
        .map(ReadDeclarationResponse::getDeclaration)
        .recover(failure -> failure instanceof InvalidStatusException status && status.actualStatus() == GrpcStatus.NOT_FOUND
            ? Future.succeededFuture(Declaration.getDefaultInstance())
            : Future.failedFuture(failure))
        .compose(current -> current.equals(declaration)
            ? Future.succeededFuture()
            : SchemaGrpcClient.create(client).writeDeclaration(WriteDeclarationRequest.newBuilder().setDeclaration(
                declaration).build()).mapEmpty());
  }
}
