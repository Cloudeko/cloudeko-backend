package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.connection.internal.ServiceConnection;
import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;
import io.vertx.grpc.server.StatusException;
import java.lang.System.Logger.Level;

abstract class CallHandler<Request, Response> implements Handler<GrpcServerRequest<Request, Response>> {

  private static final System.Logger LOGGER = System.getLogger(CallHandler.class.getName());

  protected User getUser() {
    return UserLocal.USER.get(Vertx.currentContext());
  }

  protected ServiceConnection getConnection() {
    return (ServiceConnection) getUser();
  }

  protected void fail(GrpcServerResponse<Request, Response> response, Throwable failure) {
    if (failure instanceof StatusException) {
      response.fail(failure);
      return;
    }
    LOGGER.log(Level.ERROR, "A call failed.", failure);
    response.fail(new StatusException(GrpcStatus.INTERNAL, "The call failed because of an internal error. The"
        + " log of the backend has the details."));
  }
}
