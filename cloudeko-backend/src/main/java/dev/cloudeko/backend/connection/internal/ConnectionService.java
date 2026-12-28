package dev.cloudeko.backend.connection.internal;

import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.AuthenticationProvider;
import io.vertx.ext.auth.authentication.Credentials;
import java.time.Duration;

public interface ConnectionService extends AuthenticationProvider {

  /**
   * Connects a service. The service sends the token of the connection with each call.
   *
   * @param idleTimeout the time after which a connection without calls and open streams ends
   */
  ServiceConnection connect(ServiceName service, Duration idleTimeout);

  /**
   * Returns the connection with this token, and restarts its idle timeout. It fails when no open connection has the
   * token.
   */
  @Override
  Future<User> authenticate(Credentials credentials);
}
