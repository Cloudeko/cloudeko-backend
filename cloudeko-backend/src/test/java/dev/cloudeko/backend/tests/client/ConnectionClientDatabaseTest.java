package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.backend.api.v1.Subject;
import dev.cloudeko.backend.client.BackendClient;
import dev.cloudeko.backend.client.BackendClientOptions;
import dev.cloudeko.backend.client.BackendException;
import dev.cloudeko.backend.client.ConnectOptions;
import dev.cloudeko.backend.client.Watch;
import dev.cloudeko.backend.examples.v1.Project;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

public abstract class ConnectionClientDatabaseTest extends ClientDatabaseTest {

  @Test
  void refusesANameAndATimeoutThatAreWrong() {
    assertFails(client.connect("Alarm"), GrpcStatus.INVALID_ARGUMENT, "'service'");
    assertFails(client.connect("alarm", new ConnectOptions().setIdleTimeout(1_000L)), GrpcStatus.INVALID_ARGUMENT,
        "'idle_timeout'");
  }

  @Test
  void needsASocket() {
    assertThatIllegalArgumentException().isThrownBy(() -> BackendClient.create(vertx, new BackendClientOptions()))
        .withMessageContaining("'socket'");
  }

  @Test
  void connectsAgainAfterTheServiceStartedAgain() throws TimeoutException {
    stop();
    Throwable failure = catchThrowable(() -> projects.record("ledger").get().await(TIMEOUT));
    start();

    List<Project> read = Future.all(IntStream.range(0, 20).mapToObj(_ -> projects.record("ledger").get()).toList())
        .<List<Project>> map(results -> results.list()).await(TIMEOUT);

    assertThat(failure).isNotNull().isNotInstanceOf(BackendException.class);
    assertThat(read).hasSize(20).extracting(Project::getId).containsOnly("ledger");
  }

  @Test
  void keepsItsConnectionWhenAPersonsTokenIsWrong() throws TimeoutException {
    Watch<Project> watch = projects.query().watch();
    List<Object> changes = new CopyOnWriteArrayList<>();
    watch.handler(changes::add);
    Awaitility.await().atMost(TIMEOUT).until(() -> changes.size() == 1);

    Stream.of("x", "a.b.c", "eyJ0eXAiOiJ0eG50b2tlbitqd3QifQ.e30.x").forEach(token -> assertFails(connection.asSubject(
        token).getSubject(), GrpcStatus.UNAUTHENTICATED));
    assertFails(connection.authentication().refresh("x"), GrpcStatus.UNAUTHENTICATED);
    projects.create(createProject("orders")).save().await(TIMEOUT);

    Awaitility.await().atMost(TIMEOUT).until(() -> changes.size() == 2);
    assertThatIllegalArgumentException().isThrownBy(() -> connection.asSubject("")).withMessageContaining("'token'");
  }

  @Test
  void refusesEveryCallAfterItsEnd() throws TimeoutException {
    connection.close().await(TIMEOUT);
    connection.close().await(TIMEOUT);

    assertThat(catchThrowable(() -> backend.getSubject().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("'alarm'");
  }

  @Test
  void closesWithoutItsService() throws TimeoutException {
    stop();
    client.close().await(TIMEOUT);

    assertThat(catchThrowable(() -> backend.getSubject().await(TIMEOUT))).isInstanceOf(IllegalStateException.class);
    start();
  }

  @Test
  void worksFromManyThreads() throws Exception {
    try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
      List<java.util.concurrent.Future<Subject>> subjects = threads
          .invokeAll(IntStream.range(0, 100).<Callable<Subject>> mapToObj(
              _ -> () -> backend.getSubject().await(TIMEOUT)).toList());
      for (java.util.concurrent.Future<Subject> subject : subjects) {
        assertThat(subject.get()).isEqualTo(Subject.getDefaultInstance());
      }
    }
  }
}
