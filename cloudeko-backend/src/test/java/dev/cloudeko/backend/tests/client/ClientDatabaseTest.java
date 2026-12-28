package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.client.AccountCollection;
import dev.cloudeko.backend.client.BackendClient;
import dev.cloudeko.backend.client.BackendClientOptions;
import dev.cloudeko.backend.client.BackendConnection;
import dev.cloudeko.backend.client.BackendException;
import dev.cloudeko.backend.client.Flow;
import dev.cloudeko.backend.client.RecordCollection;
import dev.cloudeko.backend.client.ServiceBackend;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.tests.service.ServiceDatabaseTest;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

public abstract class ClientDatabaseTest extends ServiceDatabaseTest {

  protected BackendClient client;
  protected BackendConnection connection;
  protected ServiceBackend backend;
  protected RecordCollection<Project> projects;
  protected RecordCollection<Alarm> alarms;
  protected AccountCollection<User> users;

  @BeforeEach
  void connectClient() throws TimeoutException {
    client = BackendClient.create(vertx, new BackendClientOptions().setSocket(options.getSocket()));
    connection = client.connect("alarm").await(TIMEOUT);
    backend = connection.asService();
    projects = backend.collection(Project.getDefaultInstance());
    alarms = backend.collection(Alarm.getDefaultInstance());
    users = backend.accounts(User.getDefaultInstance());
    projects.create(createProject("ledger")).save().await(TIMEOUT);
  }

  @AfterEach
  void closeClient() throws TimeoutException {
    client.close().await(TIMEOUT);
  }

  protected Alarm createAlarm(String id, String project) {
    return Alarm.newBuilder().setId(id).setProjectId(project).setSignal("boiler/" + id).setState(Alarm.State.ACTIVE)
        .build();
  }

  protected Alarm createAlarm(String id) throws TimeoutException {
    return alarms.create(createAlarm(id, "ledger")).save().await(TIMEOUT);
  }

  protected User createAccount(String id) throws TimeoutException {
    savePeopleCollections();
    return users.create(User.newBuilder().setId(id).setUsername(id).build(), PASSWORD).save().await(TIMEOUT);
  }

  protected void createRole(String id, String... permissions) throws TimeoutException {
    backend.role(id).setPermissions(permissions).await(TIMEOUT);
  }

  protected Tokens signIn(String username) throws TimeoutException {
    return connection.authentication().flows().start("sign-in").compose(flow -> flow.password(username, PASSWORD)).map(
        Flow::getTokens).await(TIMEOUT);
  }

  protected void assertFails(Future<?> call, GrpcStatus status, String... parts) {
    assertThat(catchThrowable(() -> call.await(TIMEOUT))).isInstanceOfSatisfying(BackendException.class, failure -> {
      assertThat(failure.getStatus()).as(failure.getMessage()).isEqualTo(status);
      assertThat(parts).allSatisfy(part -> assertThat(failure.getMessage()).contains(part));
    });
  }

  protected <M extends Message> List<String> getIds(List<M> records) {
    return records.stream().map(record -> (String) record.getField(record.getDescriptorForType().findFieldByName("id")))
        .toList();
  }
}
