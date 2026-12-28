package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.DeleteBindingRequest;
import dev.cloudeko.backend.permission.internal.BindingService;
import io.vertx.core.Future;

class DeleteBindingHandler extends UnaryHandler<DeleteBindingRequest, Empty> {

  private final BindingService bindings;

  DeleteBindingHandler(BindingService bindings) {
    this.bindings = bindings;
  }

  @Override
  protected Future<Empty> respond(DeleteBindingRequest request) {
    return bindings.delete(getUser(), request.getBinding()).map(Empty.getDefaultInstance());
  }
}
