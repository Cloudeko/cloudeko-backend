package dev.cloudeko.backend.impl;

import io.vertx.core.Future;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;

abstract class UnaryHandler<Request, Response> extends CallHandler<Request, Response> {

  @Override
  public void handle(GrpcServerRequest<Request, Response> call) {
    GrpcServerResponse<Request, Response> response = call.response();
    call.handler(request -> Future.succeededFuture().compose(_ -> respond(request)).onComplete(response::end,
        failure -> fail(response, failure)));
  }

  protected abstract Future<Response> respond(Request request);
}
