package dev.cloudeko.backend.impl;

import com.google.protobuf.Descriptors.ServiceDescriptor;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.AccountServiceGrpcService;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Handler;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.common.ServiceName;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.Service;
import java.util.List;

class AccountGrpcService implements Service {

  private final RecordService records;
  private final CollectionCatalog catalog;
  private final AccountAdministration accounts;
  private final ClientApplicationService clients;

  AccountGrpcService(RecordService records, CollectionCatalog catalog, AccountAdministration accounts,
      ClientApplicationService clients) {
    this.records = records;
    this.catalog = catalog;
    this.accounts = accounts;
    this.clients = clients;
  }

  @Override
  public ServiceName name() {
    return AccountServiceGrpcService.SERVICE_NAME;
  }

  @Override
  public ServiceDescriptor descriptor() {
    return AccountServiceGrpcService.SERVICE_DESCRIPTOR;
  }

  @Override
  public List<ServiceMethod<?, ?>> methods() {
    return AccountServiceGrpcService.all();
  }

  @Override
  @SuppressWarnings("unchecked")
  public <Request, Response> Handler<GrpcServerRequest<Request, Response>> handler(
      ServiceMethod<Request, Response> method) {
    Handler<?> handler = switch (method.methodName()) {
      case "SetPassword" -> new SetPasswordHandler(records, catalog, accounts);
      case "RequireNewPassword" -> new RequireNewPasswordHandler(records, catalog, accounts);
      case "ListSessions" -> new ListSessionsHandler(records, catalog, accounts);
      case "EndSession" -> new EndSessionHandler(records, catalog, accounts);
      case "EndSessions" -> new EndSessionsHandler(records, catalog, accounts);
      case "ListFactors" -> new ListFactorsHandler(records, catalog, accounts);
      case "DeleteFactor" -> new DeleteFactorHandler(records, catalog, accounts);
      case "RenewClientSecret" -> new RenewClientSecretHandler(records, clients);
      default -> throw new IllegalArgumentException("The service has no method '" + method.methodName() + "'.");
    };
    return (Handler<GrpcServerRequest<Request, Response>>) handler;
  }
}
