package dev.cloudeko.backend.connection.impl;

import dev.cloudeko.backend.connection.internal.ConnectionService;
import dev.cloudeko.backend.connection.internal.ServiceConnection;
import dev.cloudeko.backend.connection.internal.ServiceName;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.CredentialValidationException;
import io.vertx.ext.auth.authentication.Credentials;
import io.vertx.ext.auth.authentication.TokenCredentials;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

public class ConnectionServiceImpl implements ConnectionService {

  private final Vertx vertx;
  private final Map<String, ServiceConnectionImpl> connectionsByToken = new HashMap<>();

  public ConnectionServiceImpl(Vertx vertx) {
    this.vertx = vertx;
  }

  @Override
  public ServiceConnection connect(ServiceName service, Duration idleTimeout) {
    ServiceConnectionImpl connection = new ServiceConnectionImpl(vertx, service, idleTimeout);
    connectionsByToken.put(connection.getToken(), connection);
    connection.getCloseFuture().onComplete(_ -> connectionsByToken.remove(connection.getToken()));
    return connection;
  }

  @Override
  public Future<User> authenticate(Credentials credentials) {
    ServiceConnectionImpl connection = credentials instanceof TokenCredentials token
        ? connectionsByToken.get(token.getToken())
        : null;
    if (connection == null) {
      return Future.failedFuture(new CredentialValidationException("The token is not one of a connection that is open."
          + " Connect again."));
    }
    connection.restartIdleTimer();
    return Future.succeededFuture(connection);
  }
}
