package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.CreateBindingRequest;
import dev.cloudeko.backend.permission.internal.BindingService;
import io.vertx.core.Future;

class CreateBindingHandler extends UnaryHandler<CreateBindingRequest, Empty> {

  private final BindingService bindings;

  CreateBindingHandler(BindingService bindings) {
    this.bindings = bindings;
  }

  @Override
  protected Future<Empty> respond(CreateBindingRequest request) {
    return bindings.create(getUser(), request.getBinding()).map(Empty.getDefaultInstance());
  }
}
