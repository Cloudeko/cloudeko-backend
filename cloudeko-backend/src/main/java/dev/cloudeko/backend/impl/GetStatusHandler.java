package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.GetStatusRequest;
import dev.cloudeko.backend.api.v1.GetStatusResponse;
import io.vertx.core.Future;

class GetStatusHandler extends UnaryHandler<GetStatusRequest, GetStatusResponse> {

  @Override
  protected Future<GetStatusResponse> respond(GetStatusRequest request) {
    return Future.succeededFuture(GetStatusResponse.newBuilder().setVersion(Version.VERSION).build());
  }
}
