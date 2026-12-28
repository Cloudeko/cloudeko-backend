package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.DisconnectRequest;
import io.vertx.core.Future;

class DisconnectHandler extends UnaryHandler<DisconnectRequest, Empty> {

  @Override
  protected Future<Empty> respond(DisconnectRequest request) {
    getConnection().close();
    return Future.succeededFuture(Empty.getDefaultInstance());
  }
}
