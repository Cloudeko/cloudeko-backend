package dev.cloudeko.backend.impl;

import com.google.protobuf.Descriptors.ServiceDescriptor;
import dev.cloudeko.backend.api.v1.AccessServiceGrpcService;
import dev.cloudeko.backend.permission.internal.BindingService;
import dev.cloudeko.backend.permission.internal.RoleService;
import io.vertx.core.Handler;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.common.ServiceName;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.Service;
import java.util.List;

class AccessGrpcService implements Service {

  private final RoleService roles;
  private final BindingService bindings;

  AccessGrpcService(RoleService roles, BindingService bindings) {
    this.roles = roles;
    this.bindings = bindings;
  }

  @Override
  public ServiceName name() {
    return AccessServiceGrpcService.SERVICE_NAME;
  }

  @Override
  public ServiceDescriptor descriptor() {
    return AccessServiceGrpcService.SERVICE_DESCRIPTOR;
  }

  @Override
  public List<ServiceMethod<?, ?>> methods() {
    return AccessServiceGrpcService.all();
  }

  @Override
  @SuppressWarnings("unchecked")
  public <Request, Response> Handler<GrpcServerRequest<Request, Response>> handler(
      ServiceMethod<Request, Response> method) {
    Handler<?> handler = switch (method.methodName()) {
      case "SetRole" -> new SetRoleHandler(roles);
      case "GetRole" -> new GetRoleHandler(roles);
      case "ListRoles" -> new ListRolesHandler(roles);
      case "DeleteRole" -> new DeleteRoleHandler(roles);
      case "CreateBinding" -> new CreateBindingHandler(bindings);
      case "ListBindings" -> new ListBindingsHandler(bindings);
      case "DeleteBinding" -> new DeleteBindingHandler(bindings);
      default -> throw new IllegalArgumentException("The service has no method '" + method.methodName() + "'.");
    };
    return (Handler<GrpcServerRequest<Request, Response>>) handler;
  }
}
