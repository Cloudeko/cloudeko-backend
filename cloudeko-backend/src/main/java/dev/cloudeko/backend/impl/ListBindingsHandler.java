package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.ListBindingsRequest;
import dev.cloudeko.backend.api.v1.ListBindingsResponse;
import dev.cloudeko.backend.permission.internal.BindingService;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

class ListBindingsHandler extends UnaryHandler<ListBindingsRequest, ListBindingsResponse> {

  private final BindingService bindings;

  ListBindingsHandler(BindingService bindings) {
    this.bindings = bindings;
  }

  @Override
  protected Future<ListBindingsResponse> respond(ListBindingsRequest request) {
    Future<List<Binding>> bindingList = switch (request.getParentCase()) {
      case RESOURCE -> bindings.listByResource(getUser(), new ResourceName(request.getResource().getType(), request
          .getResource().getId()));
      case ROLE -> bindings.listByRole(getUser(), request.getRole());
      case ACCOUNT -> bindings.listByAccount(getUser(), request.getAccount());
      case PARENT_NOT_SET -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'resource', 'role', or"
          + " 'account' is required.");
    };
    return bindingList.map(list -> ListBindingsResponse.newBuilder().addAllBindings(list).build());
  }
}
