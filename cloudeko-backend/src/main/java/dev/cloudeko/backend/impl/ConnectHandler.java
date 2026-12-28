package dev.cloudeko.backend.impl;

import com.google.protobuf.Timestamp;
import com.google.protobuf.util.Durations;
import dev.cloudeko.backend.api.v1.ConnectRequest;
import dev.cloudeko.backend.api.v1.Connection;
import dev.cloudeko.backend.connection.internal.ConnectionService;
import dev.cloudeko.backend.connection.internal.ServiceConnection;
import dev.cloudeko.backend.connection.internal.ServiceName;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Duration;
import java.time.Instant;

class ConnectHandler extends UnaryHandler<ConnectRequest, Connection> {

  private static final Duration DEFAULT_IDLE_TIMEOUT = Duration.ofMinutes(15);
  private static final Duration MIN_IDLE_TIMEOUT = Duration.ofSeconds(10);
  private static final Duration MAX_IDLE_TIMEOUT = Duration.ofHours(24);

  private final ConnectionService connections;

  ConnectHandler(ConnectionService connections) {
    this.connections = connections;
  }

  @Override
  protected Future<Connection> respond(ConnectRequest request) {
    ServiceName service = new ServiceName(request.getService());
    Duration idleTimeout = request.hasIdleTimeout() ? toDuration(request) : DEFAULT_IDLE_TIMEOUT;
    if (idleTimeout.compareTo(MIN_IDLE_TIMEOUT) < 0 || idleTimeout.compareTo(MAX_IDLE_TIMEOUT) > 0) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'idle_timeout' must be from " + MIN_IDLE_TIMEOUT
          .toSeconds() + " s to " + MAX_IDLE_TIMEOUT.toSeconds() + " s, not " + idleTimeout.toSeconds() + " s.");
    }
    ServiceConnection connection = connections.connect(service, idleTimeout);
    return Future.succeededFuture(Connection.newBuilder().setToken(connection.getToken()).setExpireTime(Timestamp
        .newBuilder().setSeconds(Instant.now().plus(idleTimeout).getEpochSecond())).build());
  }

  private Duration toDuration(ConnectRequest request) {
    if (!Durations.isValid(request.getIdleTimeout())) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'idle_timeout' is not a duration.");
    }
    return Duration.ofSeconds(request.getIdleTimeout().getSeconds(), request.getIdleTimeout().getNanos());
  }
}
