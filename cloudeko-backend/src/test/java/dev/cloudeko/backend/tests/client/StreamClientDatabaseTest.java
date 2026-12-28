package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.awaitility.Awaitility.await;

import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.client.BackendException;
import dev.cloudeko.backend.client.Batch;
import dev.cloudeko.backend.client.RecordChange;
import dev.cloudeko.backend.client.RecordChange.Added;
import dev.cloudeko.backend.client.RecordChange.Changed;
import dev.cloudeko.backend.client.RecordChange.Removed;
import dev.cloudeko.backend.client.RecordWrite.Created;
import dev.cloudeko.backend.client.RecordWrite.Deleted;
import dev.cloudeko.backend.client.RecordWrite.Updated;
import dev.cloudeko.backend.client.Trigger;
import dev.cloudeko.backend.client.TriggerEvent;
import dev.cloudeko.backend.client.Watch;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.Project;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

public abstract class StreamClientDatabaseTest extends ClientDatabaseTest {

  private final List<String> messages = new CopyOnWriteArrayList<>();

  private Watch<Alarm> watch() {
    return alarms.query().where("project_id = {}", "ledger").watch();
  }

  private void addMessage(RecordChange<Alarm> change) {
    messages.add(switch (change) {
      case Added(Alarm alarm) -> "+" + alarm.getId();
      case Changed(Alarm alarm) -> "~" + alarm.getId();
      case Removed(String id) -> "-" + id;
    });
  }

  private Future<Void> addMessage(TriggerEvent<Alarm> event) {
    messages.add(describe(event));
    return Future.succeededFuture();
  }

  private String describe(TriggerEvent<Alarm> event) {
    return switch (event.write()) {
      case Created(Alarm alarm) -> "+" + alarm.getId();
      case Updated(Alarm before, Alarm alarm) -> before.getSignal() + ">" + alarm.getSignal();
      case Deleted(Alarm alarm) -> "-" + alarm.getId();
    };
  }

  private void awaitSeen(String... expected) {
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(messages).containsExactly(expected));
  }

  @Test
  void givesTheRecordsAndThenEachChange() throws TimeoutException {
    createAlarm("a1");
    Watch<Alarm> watch = watch().handler(this::addMessage);
    awaitSeen("+a1");

    createAlarm("a2");
    alarms.record("a1").update().set("signal", "x").save().await(TIMEOUT);
    alarms.record("a2").delete().await(TIMEOUT);
    awaitSeen("+a1", "+a2", "~a1", "-a2");
    watch.close().await(TIMEOUT);
    createAlarm("a3");

    awaitSeen("+a1", "+a2", "~a1", "-a2");
  }

  @Test
  void givesOnlyTheDifferenceAfterTheServiceStartedAgain() throws TimeoutException {
    createAlarm("a1");
    createAlarm("a2");
    createAlarm("a3");
    watch().handler(this::addMessage);
    awaitSeen("+a1", "+a2", "+a3");

    stop();
    start();
    backend.batch().add(alarms.record("a1").update().set("signal", "x")).delete(alarms.query().where("id = {}", "a2"))
        .add(alarms.create(createAlarm("a4", "ledger"))).send().await(TIMEOUT);

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(messages).hasSize(6).startsWith("+a1", "+a2", "+a3").contains(
        "~a1", "-a2", "+a4"));
  }

  @Test
  void waitsForAReaderThatPauses() throws TimeoutException {
    createAlarm("a1");
    createAlarm("a2");
    Watch<Alarm> watch = watch().pause().handler(this::addMessage);

    watch.fetch(1);
    awaitSeen("+a1");
    watch.resume();

    awaitSeen("+a1", "+a2");
  }

  @Test
  void keepsEveryChangeForAReaderThatIsSlow() throws TimeoutException {
    for (int part = 0; part < 3; part++) {
      Batch batch = backend.batch();
      IntStream.range(part * 300, (part + 1) * 300).forEach(id -> batch.add(alarms.create(createAlarm("a" + id, "ledger"))));
      batch.send().await(TIMEOUT);
    }
    Watch<Alarm> watch = watch().pause().handler(this::addMessage);

    watch.fetch(1);
    await().atMost(TIMEOUT).until(() -> messages.size() == 1);
    createAlarm("last");
    watch.fetch(2);
    await().atMost(TIMEOUT).until(() -> messages.size() == 3);
    watch.resume();

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(messages).hasSize(901).doesNotHaveDuplicates().endsWith(
        "+last"));
  }

  @Test
  void dropsTheChangesThatWaitWhenAWatchCloses() throws TimeoutException {
    createAlarm("a1");
    createAlarm("a2");
    Promise<Void> streamEnd = Promise.promise();
    Watch<Alarm> watch = watch().pause().endHandler(streamEnd::complete).exceptionHandler(streamEnd::fail)
        .handler(this::addMessage);
    watch.fetch(1);
    awaitSeen("+a1");

    watch.close().await(TIMEOUT);
    streamEnd.future().await(TIMEOUT);
    watch.resume();
    createAlarm("a3");

    awaitSeen("+a1");
  }

  @Test
  void goesOnWithAWatchWhoseHandlerThrows() throws TimeoutException {
    createAlarm("a1");
    watch().handler(change -> {
      addMessage(change);
      throw new IllegalStateException("The handler fails.");
    });
    awaitSeen("+a1");

    createAlarm("a2");

    awaitSeen("+a1", "+a2");
  }

  @Test
  void failsTheWatchAndTheTriggerOfAConnectionThatIsClosed() throws TimeoutException {
    AtomicReference<Throwable> failure = new AtomicReference<>();
    connection.close().await(TIMEOUT);

    watch().handler(this::addMessage).exceptionHandler(failure::set);

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(failure.get()).isInstanceOf(IllegalStateException.class));
    assertThat(catchThrowable(() -> backend.trigger(Alarm.getDefaultInstance(), "publish").start(this::addMessage).await(
        TIMEOUT))).isInstanceOf(IllegalStateException.class).hasMessageContaining("closed");
  }

  @Test
  void endsAWatchWithItsConnection() throws TimeoutException {
    Promise<Void> streamEnd = Promise.promise();
    watch().endHandler(streamEnd::complete).exceptionHandler(streamEnd::fail).handler(this::addMessage);
    createAlarm("a1");
    awaitSeen("+a1");

    connection.close().await(TIMEOUT);

    streamEnd.future().await(TIMEOUT);
  }

  @Test
  void endsAWatchWithTheSessionOfItsReader() throws TimeoutException {
    createAccount("anne");
    createRole("operator", "alarms.get");
    projects.record("ledger").access().binding("operator", "anne").create().await(TIMEOUT);
    createAlarm("a1");
    Tokens tokens = signIn("anne");
    AtomicReference<Throwable> failure = new AtomicReference<>();
    connection.asSubject(tokens.getAccessToken()).collection(Alarm.getDefaultInstance()).record("a1").watch()
        .exceptionHandler(failure::set).handler(this::addMessage);
    awaitSeen("+a1");

    connection.authentication().signOut(tokens.getAccessToken()).await(TIMEOUT);

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(failure.get()).isInstanceOfSatisfying(BackendException.class,
        cause -> assertThat(cause.getStatus()).isEqualTo(GrpcStatus.UNAUTHENTICATED)));
  }

  @Test
  void failsAWatchThatTheServiceRefuses() {
    AtomicReference<Throwable> failure = new AtomicReference<>();

    alarms.query().where("nothing = {}", 1).watch().exceptionHandler(failure::set).handler(this::addMessage);

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(failure.get()).isInstanceOfSatisfying(BackendException.class,
        cause -> assertThat(cause.getStatus()).isEqualTo(GrpcStatus.INVALID_ARGUMENT)));
    assertThatIllegalStateException().isThrownBy(() -> alarms.query().orderBy("signal").watch()).withMessageContaining(
        "order");
  }

  @Test
  void runsATriggerForEachWrite() throws TimeoutException {
    createAlarm("a1");
    Trigger<Alarm> trigger = backend.trigger(Alarm.getDefaultInstance(), "publish");
    trigger.start(this::addMessage).await(TIMEOUT);
    awaitSeen("+a1");

    alarms.record("a1").update().set("signal", "x").save().await(TIMEOUT);
    alarms.record("a1").delete().await(TIMEOUT);
    awaitSeen("+a1", "boiler/a1>x", "-a1");
    trigger.stop().await(TIMEOUT);
    createAlarm("a2");
    assertThat(messages).hasSize(3);
    trigger.start(this::addMessage).await(TIMEOUT);

    awaitSeen("+a1", "boiler/a1>x", "-a1", "+a2");
    assertThat(trigger.getName()).isEqualTo("publish");
  }

  @Test
  void refusesATriggerThatNobodyDeclared() throws TimeoutException {
    assertFails(backend.trigger(Alarm.getDefaultInstance(), "nothing").start(this::addMessage), GrpcStatus.NOT_FOUND,
        "'nothing'");
    assertFails(backend.trigger(Project.getDefaultInstance(), "publish").start(_ -> Future.succeededFuture()),
        GrpcStatus.NOT_FOUND);
    Trigger<Alarm> trigger = backend.trigger(Alarm.getDefaultInstance(), "publish");
    trigger.stop().await(TIMEOUT);
    trigger.start(this::addMessage).await(TIMEOUT);

    assertThat(catchThrowable(() -> trigger.start(this::addMessage).await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("'publish'");
  }

  @Test
  void runsATriggerAgainForAnEventThatFailed() throws TimeoutException {
    createAlarm("a1");
    alarms.record("a1").update().set("signal", "x").save().await(TIMEOUT);
    createAlarm("a2");
    List<String> ids = new CopyOnWriteArrayList<>();

    backend.trigger(Alarm.getDefaultInstance(), "publish").start(event -> {
      messages.add(describe(event));
      if (event.write() instanceof Created(Alarm alarm) && alarm.getId().equals("a1")) {
        ids.add(event.id());
        if (ids.size() == 1) {
          throw new IllegalStateException("The first attempt fails.");
        }
      }
      return Future.succeededFuture();
    }).await(TIMEOUT);

    awaitSeen("+a1", "+a2", "+a1", "boiler/a1>x");
    assertThat(ids).hasSize(2).containsOnly(ids.getFirst());
  }

  @Test
  void goesOnWithATriggerAfterTheServiceStartedAgain() throws TimeoutException {
    Promise<Void> work = Promise.promise();
    createAlarm("a1");
    backend.trigger(Alarm.getDefaultInstance(), "publish").start(event -> {
      messages.add(describe(event));
      return event.write() instanceof Created(Alarm alarm) && alarm.getId().equals("a1")
          ? work.future()
          : Future.succeededFuture();
    }).await(TIMEOUT);
    awaitSeen("+a1");

    stop();
    start();
    createAlarm("a2");
    awaitSeen("+a1", "+a2");
    work.complete();
    alarms.record("a1").delete().await(TIMEOUT);

    awaitSeen("+a1", "+a2", "-a1");
  }

  @Test
  void waitsForTheFunctionsOfATriggerThatStops() throws TimeoutException {
    Promise<Void> work = Promise.promise();
    createAlarm("a1");
    Trigger<Alarm> trigger = backend.trigger(Alarm.getDefaultInstance(), "publish");
    trigger.start(event -> {
      messages.add(describe(event));
      return work.future();
    }).await(TIMEOUT);
    awaitSeen("+a1");

    Future<Void> stop = trigger.stop();
    projects.query().count().await(TIMEOUT);
    assertThat(stop.isComplete()).isFalse();
    work.complete();
    stop.await(TIMEOUT);

    trigger.start(this::addMessage).await(TIMEOUT);
    alarms.record("a1").delete().await(TIMEOUT);
    awaitSeen("+a1", "-a1");
  }

  @Test
  void tellsWhoWrote() throws TimeoutException {
    createAccount("anne");
    createRole("editor", "alarms.get", "alarms.update");
    projects.record("ledger").access().binding("editor", "anne").create().await(TIMEOUT);
    createAlarm("a1");
    List<TriggerEvent<Alarm>> events = new CopyOnWriteArrayList<>();
    backend.trigger(Alarm.getDefaultInstance(), "publish").start(event -> {
      events.add(event);
      return Future.succeededFuture();
    }).await(TIMEOUT);

    connection.asSubject(signIn("anne").getAccessToken()).collection(Alarm.getDefaultInstance()).record("a1").update().set(
        "state", Alarm.State.ACKNOWLEDGED).string("acknowledged_by").setSubject().save().await(TIMEOUT);

    await().atMost(TIMEOUT).until(() -> events.size() == 2);
    assertThat(events).extracting(TriggerEvent::account).containsExactly("", "anne");
    assertThat(((Updated<Alarm>) events.getLast().write()).record().getAcknowledgedBy()).isEqualTo("anne");
  }

  @Test
  void watchesOneRecord() throws TimeoutException {
    projects.create(createProject("orders")).save().await(TIMEOUT);
    List<RecordChange<Project>> changes = new CopyOnWriteArrayList<>();
    projects.record("ledger").watch().handler(changes::add);
    await().atMost(TIMEOUT).until(() -> changes.size() == 1);

    projects.record("orders").update().set("display_name", "x").save().await(TIMEOUT);
    projects.record("ledger").update().set("display_name", "y").save().await(TIMEOUT);

    await().atMost(TIMEOUT).until(() -> changes.size() == 2);
    assertThat(changes.getLast()).isInstanceOfSatisfying(Changed.class, change -> assertThat(((Project) change.record())
        .getDisplayName()).isEqualTo("y"));
  }
}
