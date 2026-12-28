package dev.cloudeko.backend.connection.impl;

import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.connection.internal.ServiceConnection;
import dev.cloudeko.backend.connection.internal.ServiceName;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class ServiceConnectionImpl implements ServiceConnection {

  private final Vertx vertx;
  private final ServiceName service;
  private final Duration idleTimeout;
  private final String token = Secret.create().value();
  private final Set<CollectionStream<?>> streams = new HashSet<>();
  private final Promise<Void> closePromise = Promise.promise();
  private long timerId = -1;

  ServiceConnectionImpl(Vertx vertx, ServiceName service, Duration idleTimeout) {
    this.vertx = vertx;
    this.service = service;
    this.idleTimeout = idleTimeout;
    restartIdleTimer();
  }

  @Override
  public String getToken() {
    return token;
  }

  @Override
  public String getService() {
    return service.value();
  }

  @Override
  public JsonObject principal() {
    return service.toUser().principal();
  }

  @Override
  public JsonObject attributes() {
    return new JsonObject();
  }

  @Override
  public User merge(User other) {
    throw new UnsupportedOperationException("A connection belongs to one service only.");
  }

  void restartIdleTimer() {
    vertx.cancelTimer(timerId);
    if (streams.isEmpty() && !closePromise.future().isComplete()) {
      timerId = vertx.setTimer(idleTimeout.toMillis(), _ -> close());
    }
  }

  @Override
  public void addStream(CollectionStream<?> stream) {
    streams.add(stream);
    vertx.cancelTimer(timerId);
    stream.getCloseFuture().onComplete(_ -> {
      streams.remove(stream);
      restartIdleTimer();
    });
  }

  @Override
  public Future<Void> getCloseFuture() {
    return closePromise.future();
  }

  @Override
  public void close() {
    if (closePromise.tryComplete()) {
      vertx.cancelTimer(timerId);
      List.copyOf(streams).forEach(stream -> stream.fail(new StatusException(GrpcStatus.UNAUTHENTICATED,
          "The connection has ended. Connect again.")));
    }
  }
}
