package dev.cloudeko.backend.impl;

import com.google.protobuf.Descriptors.ServiceDescriptor;
import dev.cloudeko.backend.api.v1.TriggerServiceGrpcService;
import dev.cloudeko.backend.trigger.internal.TriggerService;
import io.vertx.core.Handler;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.common.ServiceName;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.Service;
import java.util.List;

class TriggerGrpcService implements Service {

  private final TriggerService triggers;

  TriggerGrpcService(TriggerService triggers) {
    this.triggers = triggers;
  }

  @Override
  public ServiceName name() {
    return TriggerServiceGrpcService.SERVICE_NAME;
  }

  @Override
  public ServiceDescriptor descriptor() {
    return TriggerServiceGrpcService.SERVICE_DESCRIPTOR;
  }

  @Override
  public List<ServiceMethod<?, ?>> methods() {
    return TriggerServiceGrpcService.all();
  }

  @Override
  @SuppressWarnings("unchecked")
  public <Request, Response> Handler<GrpcServerRequest<Request, Response>> handler(
      ServiceMethod<Request, Response> method) {
    Handler<?> handler = switch (method.methodName()) {
      case "RunTrigger" -> new RunTriggerHandler(triggers);
      case "AcknowledgeEvent" -> new AcknowledgeEventHandler(triggers);
      default -> throw new IllegalArgumentException("The service has no method '" + method.methodName() + "'.");
    };
    return (Handler<GrpcServerRequest<Request, Response>>) handler;
  }
}
