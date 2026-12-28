package dev.cloudeko.backend.tests.trigger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.awaitility.Awaitility.await;

import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteEvent;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.storage.v1.EventEntity;
import dev.cloudeko.backend.tests.example.PlantDescriptors;
import dev.cloudeko.backend.tests.record.RecordDatabaseTest;
import dev.cloudeko.data.Table;
import io.vertx.grpc.common.GrpcStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public abstract class TriggerDatabaseTest extends RecordDatabaseTest {

  private static final String ALARM = Alarm.getDescriptor().getFullName();

  private final List<WriteEvent> events = new CopyOnWriteArrayList<>();

  @BeforeEach
  void createProject() throws TimeoutException {
    createProject("ledger");
  }

  private CollectionStream<WriteEvent> run(List<WriteEvent> events) throws TimeoutException {
    return onContext(() -> backend.triggers.startRun(ALARM, "publish").handler(events::add));
  }

  private void acknowledge(String event) throws TimeoutException {
    backend.triggers.acknowledge(ALARM, "publish", event).await(TIMEOUT);
  }

  private List<WriteEvent> awaitEvents(List<WriteEvent> events, int count) {
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(events).hasSize(count));
    return events;
  }

  private Write createAlarm(String id) {
    return create(NEW_ALARM.toBuilder().setId(id).setSignal(id).build());
  }

  private Write rename(String id, String signal) {
    return update(Alarm.newBuilder().setId(id).setSignal(signal).build(), "signal");
  }

  private Alarm after(WriteEvent event) {
    return read(event.getAfter(), Alarm.getDefaultInstance());
  }

  private long countEvents() throws TimeoutException {
    Table<EventEntity> events = database.table(EventEntity.getDefaultInstance());
    return events.count(events.query()).await(TIMEOUT);
  }

  @Test
  void givesTheRecordBeforeAndAfterEachWrite() throws TimeoutException {
    run(events);

    Alarm createdAlarm = writeAlarm(ALARM_SERVICE, create(NEW_ALARM));
    WriteEvent creation = awaitEvents(events, 1).getFirst();
    acknowledge(creation.getId());
    Alarm renamedAlarm = writeAlarm(ALARM_SERVICE, rename("a1", "boiler/pressure"));
    WriteEvent update = awaitEvents(events, 2).get(1);
    acknowledge(update.getId());
    write(ALARM_SERVICE, delete(Alarm.getDefaultInstance(), "a1", ""));
    WriteEvent deletion = awaitEvents(events, 3).get(2);

    assertThat(creation.hasBefore()).isFalse();
    assertThat(after(creation)).isEqualTo(createdAlarm);
    assertThat(read(update.getBefore(), Alarm.getDefaultInstance())).isEqualTo(createdAlarm);
    assertThat(after(update)).isEqualTo(renamedAlarm);
    assertThat(read(deletion.getBefore(), Alarm.getDefaultInstance())).isEqualTo(renamedAlarm);
    assertThat(deletion.hasAfter()).isFalse();
    assertThat(creation.hasTime()).isTrue();
    assertThat(creation.getAccount()).isEmpty();
  }

  @Test
  void saysWhoWrote() throws TimeoutException {
    io.vertx.ext.auth.User anne = createAccount("anne");
    createRole("operator", "alarms.get", "alarms.update");
    createBinding("operator", "anne", "ledger");
    write(ALARM_SERVICE, create(NEW_ALARM));

    write(anne, rename("a1", "boiler/pressure"));
    run(events);
    acknowledge(awaitEvents(events, 1).getFirst().getId());
    WriteEvent event = awaitEvents(events, 2).get(1);

    assertThat(event.getAccount()).isEqualTo("anne");
    assertThat(event.getTransaction()).isEqualTo("transaction");
  }

  @Test
  void givesTheWritesThatHappenedWhileNoProgramRan() throws TimeoutException {
    write(ALARM_SERVICE, createAlarm("a1"), createAlarm("a2"));

    run(events);

    assertThat(awaitEvents(events, 2)).extracting(event -> after(event).getId()).containsExactly("a1", "a2");
  }

  @Test
  void keepsTheOrderOfOneRecordAndLetsTheOthersPass() throws TimeoutException {
    write(ALARM_SERVICE, createAlarm("a1"), rename("a1", "two"), rename("a1", "three"), createAlarm("a2"));

    run(events);
    List<WriteEvent> firstEvents = awaitEvents(events, 2);
    assertThat(firstEvents).extracting(event -> after(event).getSignal()).containsExactly("a1", "a2");
    acknowledge(firstEvents.get(0).getId());
    acknowledge(awaitEvents(events, 3).get(2).getId());

    assertThat(awaitEvents(events, 4)).extracting(event -> after(event).getSignal()).containsExactly("a1", "a2", "two",
        "three");
  }

  @Test
  void forgetsAnAcknowledgedEvent() throws TimeoutException {
    write(ALARM_SERVICE, createAlarm("a1"));
    CollectionStream<WriteEvent> run = run(events);
    String event = awaitEvents(events, 1).getFirst().getId();

    acknowledge(event);
    acknowledge(event);
    onContext(() -> {
      run.close();
      return run;
    });

    assertThat(countEvents()).isZero();
  }

  @Test
  void givesTheEventsOfAProgramThatStoppedToAnother() throws TimeoutException {
    write(ALARM_SERVICE, createAlarm("a1"));
    CollectionStream<WriteEvent> run = run(events);
    String event = awaitEvents(events, 1).getFirst().getId();
    List<WriteEvent> other = new CopyOnWriteArrayList<>();
    run(other);

    onContext(() -> {
      run.close();
      return run;
    });

    assertThat(awaitEvents(other, 1).getFirst().getId()).isEqualTo(event);
  }

  @Test
  void givesEachEventToOneProgram() throws TimeoutException {
    List<WriteEvent> other = new CopyOnWriteArrayList<>();
    run(events);
    run(other);

    List<Write> writes = new ArrayList<>();
    for (int i = 0; i < 150; i++) {
      writes.add(createAlarm("a" + i));
    }
    records.write(ALARM_SERVICE, writes).await(TIMEOUT);
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(events.size() + other.size())
        .isEqualTo(150));

    assertThat(Stream.concat(events.stream(), other.stream())).extracting(WriteEvent::getId)
        .doesNotHaveDuplicates();
    assertThat(events).hasSizeBetween(50, 100);
  }

  @Test
  void givesAProgramNoMoreThanAHundredEventsBeforeItAcknowledges() throws TimeoutException {
    List<Write> writes = new ArrayList<>();
    for (int i = 0; i < 101; i++) {
      writes.add(createAlarm("a" + i));
    }
    records.write(ALARM_SERVICE, writes).await(TIMEOUT);

    run(events);
    acknowledge(awaitEvents(events, 100).getFirst().getId());

    assertThat(awaitEvents(events, 101)).extracting(WriteEvent::getId).doesNotHaveDuplicates();
  }

  @Test
  void storesNoEventOfABatchThatFails() throws TimeoutException {
    failWrite(ALARM_SERVICE, createAlarm("a1"), createAlarm("a1"));

    assertThat(countEvents()).isZero();
  }

  @Test
  void runsOnlyATriggerThatTheCollectionDeclares() {
    assertFailure(catchThrowable(() -> onContext(() -> backend.triggers.startRun(ALARM, "archive"))), GrpcStatus.NOT_FOUND,
        "'archive'");
  }

  @Test
  void endsWhenASaveChangesTheCollection() throws TimeoutException {
    CollectionStream<WriteEvent> run = run(events);

    save("alarm", new PlantDescriptors().collection("Alarm", collection -> collection.addTriggers("log")));

    assertFailure(catchThrowable(() -> run.getCloseFuture().await(TIMEOUT)), GrpcStatus.UNAVAILABLE);
  }
}
