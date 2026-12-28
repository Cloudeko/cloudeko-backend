package dev.cloudeko.backend.tests.service;

import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.grpc.client.GrpcClientRequest;
import io.vertx.grpc.client.GrpcClientResponse;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.server.StatusException;
import java.util.Map;

class GrpcTestClient {

  private final GrpcClient client;
  private final SocketAddress address;

  GrpcTestClient(Vertx vertx, String socket) {
    this.client = GrpcClient.client(vertx);
    this.address = SocketAddress.domainSocketAddress(socket);
  }

  <Request, Response> Future<Response> call(ServiceMethod<Response, Request> method, Request request,
      Map<String, String> headers) {
    return send(method, request, headers).compose(response -> response.last().recover(failure -> Future.failedFuture(
        toStatus(response, failure))));
  }

  <Request, Response> Future<GrpcClientRequest<Request, Response>> stream(ServiceMethod<Response, Request> method,
      Request request, Map<String, String> headers, Handler<Response> handler) {
    return client.request(address, method).onSuccess(call -> {
      call.headers().addAll(headers);
      call.send(request).onSuccess(response -> response.handler(handler));
    });
  }

  Future<Void> end(GrpcClientRequest<?, ?> call) {
    return call.response().compose(response -> response.end().recover(failure -> Future.failedFuture(toStatus(response,
        failure))));
  }

  private <Request, Response> Future<GrpcClientResponse<Request, Response>> send(ServiceMethod<Response, Request> method,
      Request request, Map<String, String> headers) {
    return client.request(address, method).compose(call -> {
      call.headers().addAll(headers);
      return call.send(request);
    });
  }

  private Throwable toStatus(GrpcClientResponse<?, ?> response, Throwable failure) {
    return response.status() == null ? failure : new StatusException(response.status(), response.statusMessage());
  }
}
