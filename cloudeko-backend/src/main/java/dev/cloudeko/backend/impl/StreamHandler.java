package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.connection.internal.ServiceConnection;
import io.vertx.core.Future;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;

abstract class StreamHandler<Request, Response> extends CallHandler<Request, Response> {

  @Override
  public void handle(GrpcServerRequest<Request, Response> call) {
    GrpcServerResponse<Request, Response> response = call.response();
    call.handler(
        request -> Future.succeededFuture().map(_ -> createStream(request)).onComplete(stream -> send(stream, response),
            failure -> fail(response, failure)));
  }

  protected abstract CollectionStream<Response> createStream(Request request);

  private void send(CollectionStream<Response> stream, GrpcServerResponse<Request, Response> response) {
    if (getUser() instanceof ServiceConnection connection) {
      connection.addStream(stream);
    }
    response.exceptionHandler(_ -> stream.close());
    response.writeHead();
    stream.getCloseFuture().onFailure(failure -> fail(response, failure));
    stream.pipe().endOnFailure(false).to(response).onComplete(_ -> stream.close());
  }
}
