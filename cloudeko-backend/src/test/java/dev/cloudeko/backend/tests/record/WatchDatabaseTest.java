package dev.cloudeko.backend.tests.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.awaitility.Awaitility.await;

import com.google.protobuf.Any;
import com.google.protobuf.Message;
import com.google.protobuf.util.Timestamps;
import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse.ChangeCase;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.connection.impl.ConnectionServiceImpl;
import dev.cloudeko.backend.connection.internal.ServiceConnection;
import dev.cloudeko.backend.connection.internal.ServiceName;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.AlarmTransition;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.Secret;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.tests.example.PlantDescriptors;
import dev.cloudeko.backend.tests.signin.FlowDatabaseTest;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public abstract class WatchDatabaseTest extends FlowDatabaseTest {

  @Override
  protected TestBackend createBackend() {
    return new TestBackend(vertx, pool, sqlDatabase, iam, clock, Duration.ofMillis(100));
  }

  private final List<WatchRecordsResponse> messages = new CopyOnWriteArrayList<>();

  @BeforeEach
  void createAlarm() throws TimeoutException {
    createProject("ledger");
    createProject("orders");
    write(ALARM_SERVICE, create(NEW_ALARM));
  }

  private CollectionStream<WatchRecordsResponse> watch(io.vertx.ext.auth.User user, Message prototype, String filter)
      throws TimeoutException {
    return onContext(() -> records.watch(user, createQuery(prototype, filter)).handler(messages::add));
  }

  private io.vertx.ext.auth.User signInAsAnne() throws TimeoutException {
    return accessTokens.authenticate(new TokenCredentials(signIn("anne").getAccessToken())).await(TIMEOUT);
  }

  private List<WatchRecordsResponse> listChanges() {
    return messages.stream().filter(message -> !message.hasReady()).toList();
  }

  private void awaitChanges(String... changes) {
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(listChanges()).extracting(this::describe).containsExactly(
        changes));
  }

  private String describe(WatchRecordsResponse response) {
    return switch (response.getChangeCase()) {
      case ADDED -> "+" + getId(response.getAdded());
      case CHANGED -> "~" + getId(response.getChanged());
      case REMOVED_ID -> "-" + response.getRemovedId();
      case READY, CHANGE_NOT_SET -> "?";
    };
  }

  private String getId(Any record) {
    if (record.is(Project.class)) {
      return read(record, Project.getDefaultInstance()).getId();
    }
    return record.is(AlarmTransition.class)
        ? read(record, AlarmTransition.getDefaultInstance()).getId()
        : read(record, Alarm.getDefaultInstance()).getId();
  }

  private Write createAlarm(String id, String project) {
    return create(NEW_ALARM.toBuilder().setId(id).setSignal(id).setProjectId(project).build());
  }

  private Write createTransition() {
    return create(AlarmTransition.newBuilder().setId("t1").setAlarm("a1").setProjectId("ledger").setExpireTime(Timestamps
        .fromMillis(clock.instant().plusSeconds(60).toEpochMilli())).build());
  }

  private Write rename(String id, String signal) {
    return update(Alarm.newBuilder().setId(id).setSignal(signal).build(), "signal");
  }

  private Throwable getFailure(CollectionStream<?> watch) {
    return catchThrowable(() -> watch.getCloseFuture().await(TIMEOUT));
  }

  @Test
  void givesTheMatchingRecordsAndThenEachChange() throws TimeoutException {
    watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "project_id = \"ledger\"");
    awaitChanges("+a1");

    write(ALARM_SERVICE, createAlarm("a2", "ledger"), createAlarm("a3", "orders"));
    awaitChanges("+a1", "+a2");
    write(ALARM_SERVICE, rename("a1", "boiler/pressure"));
    awaitChanges("+a1", "+a2", "~a1");
    write(ALARM_SERVICE, delete(Alarm.getDefaultInstance(), "a2", ""));

    awaitChanges("+a1", "+a2", "~a1", "-a2");
    assertThat(read(listChanges().get(2).getChanged(), Alarm.getDefaultInstance())).isEqualTo(getAlarm("a1"));
  }

  @Test
  void saysOnceWhenItHasGivenTheMatchingRecords() throws TimeoutException {
    watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");
    await().atMost(TIMEOUT).until(() -> messages.size() == 2);

    write(ALARM_SERVICE, createAlarm("a2", "ledger"));
    awaitChanges("+a1", "+a2");

    assertThat(messages).extracting(WatchRecordsResponse::getChangeCase).containsExactly(ChangeCase.ADDED,
        ChangeCase.READY, ChangeCase.ADDED);
  }

  @Test
  void removesARecordThatStopsMatching() throws TimeoutException {
    watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "signal = \"boiler/temp\"");
    awaitChanges("+a1");

    write(ALARM_SERVICE, rename("a1", "boiler/pressure"));
    awaitChanges("+a1", "-a1");
    write(ALARM_SERVICE, rename("a1", "boiler/temp"));

    awaitChanges("+a1", "-a1", "+a1");
  }

  @Test
  void removesTheRecordsThatACascadeDeletes() throws TimeoutException {
    watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    write(ALARM_SERVICE, delete(Project.getDefaultInstance(), "ledger", ""));

    awaitChanges("+a1", "-a1");
  }

  @Test
  void removesARecordThatExpires() throws TimeoutException {
    write(ALARM_SERVICE, createTransition());
    watch(ALARM_SERVICE, AlarmTransition.getDefaultInstance(), "");
    awaitChanges("+t1");

    clock.add(Duration.ofMinutes(2));

    awaitChanges("+t1", "-t1");
  }

  @Test
  void givesOnlyTheLastStateToASlowReader() throws TimeoutException {
    CollectionStream<WatchRecordsResponse> watch = watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    onContext(watch::pause);
    write(ALARM_SERVICE, rename("a1", "one"));
    write(ALARM_SERVICE, rename("a1", "two"), createAlarm("a2", "ledger"));
    write(ALARM_SERVICE, rename("a1", "three"), delete(Alarm.getDefaultInstance(), "a2", ""));
    assertThat(listChanges()).hasSize(1);
    onContext(watch::resume);

    awaitChanges("+a1", "~a1");
    assertThat(read(listChanges().get(1).getChanged(), Alarm.getDefaultInstance()).getSignal()).isEqualTo("three");
  }

  @Test
  void givesMoreRecordsThanOnePage() throws TimeoutException {
    List<Write> writes = new ArrayList<>();
    for (int i = 0; i < 999; i++) {
      writes.add(createAlarm("b" + i, "orders"));
    }
    records.write(ALARM_SERVICE, writes).await(TIMEOUT);
    write(ALARM_SERVICE, createAlarm("c1", "orders"), createAlarm("c2", "orders"));

    watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(listChanges()).extracting(this::describe).hasSize(1002)
        .doesNotHaveDuplicates());
  }

  @Test
  void stopsAfterItIsClosed() throws TimeoutException {
    CollectionStream<?> watch = watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");
    onContext(() -> {
      watch.close();
      return watch;
    }).getCloseFuture().await(TIMEOUT);

    write(ALARM_SERVICE, rename("a1", "boiler/pressure"));
    watch(ALARM_SERVICE, Project.getDefaultInstance(), "id = \"orders\"");

    awaitChanges("+a1", "+orders");
  }

  @Test
  void saysNothingOfABatchThatFails() throws TimeoutException {
    watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    failWrite(ALARM_SERVICE, createAlarm("a2", "ledger"), createAlarm("a2", "ledger"));
    write(ALARM_SERVICE, createAlarm("a3", "ledger"));

    awaitChanges("+a1", "+a3");
  }

  @Test
  void followsTheRolesOfAnAccount() throws TimeoutException {
    io.vertx.ext.auth.User anne = signInAsAnne();
    createRole("viewer", "alarms.get");
    write(ALARM_SERVICE, createAlarm("a2", "orders"));
    createBinding("viewer", "anne", "ledger");
    watch(anne, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    createBinding("viewer", "anne", "orders");
    awaitChanges("+a1", "+a2");
    deleteBinding("viewer", "anne", "ledger");
    awaitChanges("+a1", "+a2", "-a1");
    write(ALARM_SERVICE, rename("a1", "hidden"), rename("a2", "boiler/pressure"));

    awaitChanges("+a1", "+a2", "-a1", "~a2");
  }

  @Test
  void endsWithTheSessionOfItsAccount() throws TimeoutException {
    io.vertx.ext.auth.User anne = signInAsAnne();
    createRole("viewer", "alarms.get");
    createBinding("viewer", "anne", "");
    CollectionStream<?> watch = watch(anne, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").setDisabled(true).build(), "disabled"));

    assertFailure(getFailure(watch), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void keepsAnIdleConnectionOpenUntilItEnds() throws TimeoutException {
    CollectionStream<?> watch = watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");
    ServiceConnection connection = onContext(() -> {
      ServiceConnection open = new ConnectionServiceImpl(vertx).connect(new ServiceName("alarm"), Duration.ofMillis(100));
      open.addStream(watch);
      return open;
    });

    vertx.timer(500, TimeUnit.MILLISECONDS).await(TIMEOUT);
    assertThat(connection.getCloseFuture().isComplete()).isFalse();
    watch.close();

    connection.getCloseFuture().await(TIMEOUT);
  }

  @Test
  void endsWhenItsAccountGetsANewPassword() throws TimeoutException {
    io.vertx.ext.auth.User anne = signInAsAnne();
    createRole("viewer", "alarms.get");
    createBinding("viewer", "anne", "");
    CollectionStream<?> watch = watch(anne, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    iam.getExchangeClient().setPassword(new AccountName("anne"), "battery staple").await(TIMEOUT);

    assertFailure(getFailure(watch), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void endsWhenTheSessionOfItsAccountExpires() throws TimeoutException {
    io.vertx.ext.auth.User anne = signInAsAnne();
    createRole("viewer", "alarms.get");
    createBinding("viewer", "anne", "");
    CollectionStream<?> watch = watch(anne, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    pool.query("UPDATE iam_session SET idle_expire_time = create_time").execute().await(TIMEOUT);
    iam.getIam().purge().await(TIMEOUT);

    assertFailure(getFailure(watch), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void refusesAnAccountWithoutAPermission() throws TimeoutException {
    io.vertx.ext.auth.User anne = signInAsAnne();

    CollectionStream<?> watch = watch(anne, ClientApplication.getDefaultInstance(), "");

    assertFailure(getFailure(watch), GrpcStatus.PERMISSION_DENIED, "clients.get");
    assertThat(listChanges()).isEmpty();
  }

  @Test
  void refusesAWrongFilter() throws TimeoutException {
    assertFailure(getFailure(watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "sound = 1")),
        GrpcStatus.INVALID_ARGUMENT, "sound");
    assertFailure(catchThrowable(() -> watch(ALARM_SERVICE, WatchRecordsResponse.getDefaultInstance(), "")),
        GrpcStatus.NOT_FOUND);
  }

  @Test
  void endsWhenASaveChangesTheCollection() throws TimeoutException {
    CollectionStream<?> watch = watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    save("alarm", new PlantDescriptors().collection("Alarm", collection -> collection.addTriggers("log")));

    assertFailure(getFailure(watch), GrpcStatus.UNAVAILABLE, "'example.plant.v1.Alarm'");
  }

  @Test
  void endsWhenTheCollectionIsDeleted() throws TimeoutException {
    CollectionStream<?> watch = watch(ALARM_SERVICE, Secret.getDefaultInstance(), "");

    deleteCollection("alarm", "example.plant.v1.Secret");

    assertFailure(getFailure(watch), GrpcStatus.UNAVAILABLE, "'example.plant.v1.Secret'");
  }

  @Test
  void goesOnAfterASaveThatDoesNotChangeTheCollection() throws TimeoutException {
    watch(ALARM_SERVICE, Alarm.getDefaultInstance(), "");
    awaitChanges("+a1");

    save("alarm", new PlantDescriptors());
    deleteCollection("alarm", "example.plant.v1.Secret");
    write(ALARM_SERVICE, createAlarm("a2", "orders"));

    awaitChanges("+a1", "+a2");
  }

  @Test
  void watchesProjects() throws TimeoutException {
    watch(ALARM_SERVICE, Project.getDefaultInstance(), "id = \"orders\" OR id = \"stock\"");
    awaitChanges("+orders");

    createProject("stock");

    awaitChanges("+orders", "+stock");
  }
}
