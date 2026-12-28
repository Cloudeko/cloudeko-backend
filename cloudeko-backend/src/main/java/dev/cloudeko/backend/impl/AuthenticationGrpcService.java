package dev.cloudeko.backend.impl;

import com.google.protobuf.Descriptors.ServiceDescriptor;
import dev.cloudeko.backend.api.v1.AuthenticationServiceGrpcService;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.FlowService;
import dev.cloudeko.backend.signin.internal.TransactionTokenService;
import io.vertx.core.Handler;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.common.ServiceName;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.Service;
import java.util.List;

class AuthenticationGrpcService implements Service {

  private final FlowService flows;
  private final AccessTokenService accessTokens;
  private final TransactionTokenService transactionTokens;

  AuthenticationGrpcService(FlowService flows, AccessTokenService accessTokens,
      TransactionTokenService transactionTokens) {
    this.flows = flows;
    this.accessTokens = accessTokens;
    this.transactionTokens = transactionTokens;
  }

  @Override
  public ServiceName name() {
    return AuthenticationServiceGrpcService.SERVICE_NAME;
  }

  @Override
  public ServiceDescriptor descriptor() {
    return AuthenticationServiceGrpcService.SERVICE_DESCRIPTOR;
  }

  @Override
  public List<ServiceMethod<?, ?>> methods() {
    return AuthenticationServiceGrpcService.all();
  }

  @Override
  @SuppressWarnings("unchecked")
  public <Request, Response> Handler<GrpcServerRequest<Request, Response>> handler(
      ServiceMethod<Request, Response> method) {
    Handler<?> handler = switch (method.methodName()) {
      case "StartFlow" -> new StartFlowHandler(flows);
      case "GetFlow" -> new GetFlowHandler(flows);
      case "ContinueFlow" -> new ContinueFlowHandler(flows);
      case "RefreshSession" -> new RefreshSessionHandler(accessTokens);
      case "SignOut" -> new SignOutHandler(accessTokens);
      case "IssueTransactionToken" -> new IssueTransactionTokenHandler(transactionTokens);
      case "RenewTransactionToken" -> new RenewTransactionTokenHandler(transactionTokens);
      case "IssueServiceToken" -> new IssueServiceTokenHandler(transactionTokens);
      default -> throw new IllegalArgumentException("The service has no method '" + method.methodName() + "'.");
    };
    return (Handler<GrpcServerRequest<Request, Response>>) handler;
  }
}
