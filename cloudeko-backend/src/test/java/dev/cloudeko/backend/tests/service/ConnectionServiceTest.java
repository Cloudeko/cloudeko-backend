package dev.cloudeko.backend.tests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.backend.connection.impl.ConnectionServiceImpl;
import dev.cloudeko.backend.connection.internal.ConnectionService;
import dev.cloudeko.backend.connection.internal.ServiceConnection;
import dev.cloudeko.backend.connection.internal.ServiceName;
import dev.cloudeko.backend.tests.VertxTest;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.CredentialValidationException;
import io.vertx.ext.auth.authentication.TokenCredentials;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConnectionServiceTest extends VertxTest {

  private Context context;
  private ConnectionService connections;

  @BeforeEach
  void createService() {
    context = vertx.getOrCreateContext();
    connections = new ConnectionServiceImpl(vertx);
  }

  private <T> T run(Supplier<Future<T>> work) throws TimeoutException {
    Promise<T> result = Promise.promise();
    context.runOnContext(_ -> work.get().onComplete(result));
    return result.future().await(TIMEOUT);
  }

  private ServiceConnection connect(Duration idleTimeout) throws TimeoutException {
    return run(() -> Future.succeededFuture(connections.connect(new ServiceName("alarm"), idleTimeout)));
  }

  private User authenticate(String token) throws TimeoutException {
    return run(() -> connections.authenticate(new TokenCredentials(token)));
  }

  @Test
  void findsAConnectionByItsToken() throws TimeoutException {
    ServiceConnection alarm = connect(Duration.ofMinutes(1));
    ServiceConnection other = connect(Duration.ofMinutes(1));

    assertThat(authenticate(alarm.getToken())).isSameAs(alarm);
    assertThat(authenticate(other.getToken())).isSameAs(other);
    assertThat(alarm.getService()).isEqualTo("alarm");
  }

  @Test
  void endsAConnectionThatIsIdle() throws TimeoutException {
    ServiceConnection connection = connect(Duration.ofMillis(100));

    connection.getCloseFuture().await(TIMEOUT);

    assertThat(catchThrowable(() -> authenticate(connection.getToken()))).isInstanceOf(CredentialValidationException.class);
  }

  @Test
  void keepsAConnectionThatIsUsed() throws TimeoutException {
    ServiceConnection connection = connect(Duration.ofSeconds(2));

    for (int i = 0; i < 3; i++) {
      vertx.timer(1, TimeUnit.SECONDS).await(TIMEOUT);
      assertThat(authenticate(connection.getToken())).isSameAs(connection);
    }

    assertThat(connection.getCloseFuture().isComplete()).isFalse();
  }

  @Test
  void forgetsAConnectionThatHasEnded() throws TimeoutException {
    ServiceConnection connection = connect(Duration.ofMinutes(1));

    run(() -> {
      connection.close();
      connection.close();
      return connection.getCloseFuture();
    });

    assertThat(catchThrowable(() -> authenticate(connection.getToken()))).isInstanceOf(CredentialValidationException.class);
  }
}
