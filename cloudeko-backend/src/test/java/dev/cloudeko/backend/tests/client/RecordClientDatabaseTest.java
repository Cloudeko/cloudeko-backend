package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.protobuf.StringValue;
import com.google.protobuf.Timestamp;
import com.google.protobuf.util.Timestamps;
import dev.cloudeko.backend.client.Batch;
import dev.cloudeko.backend.client.BatchResponse;
import dev.cloudeko.backend.client.RecordCollection;
import dev.cloudeko.backend.client.RecordPage;
import dev.cloudeko.backend.client.RecordQuery;
import dev.cloudeko.backend.client.RecordReference;
import dev.cloudeko.backend.client.WriteRequest;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.AlarmTransition;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.Secret;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.streams.ReadStream;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

public abstract class RecordClientDatabaseTest extends ClientDatabaseTest {

  private Instant toInstant(Timestamp time) {
    return Instant.ofEpochMilli(Timestamps.toMillis(time));
  }

  @Test
  void createsReadsAndDeletesARecord() throws TimeoutException {
    Alarm createdAlarm = alarms.create(createAlarm("", "ledger")).save().await(TIMEOUT);

    assertThat(createdAlarm.getId()).isNotEmpty();
    assertThat(createdAlarm.getEtag()).isNotEmpty();
    assertThat(alarms.record(createdAlarm.getId()).get().await(TIMEOUT)).isEqualTo(createdAlarm);
    assertThat(alarms.record(createdAlarm.getId()).delete().await(TIMEOUT)).isTrue();
    assertThat(alarms.record(createdAlarm.getId()).delete().await(TIMEOUT)).isFalse();
    assertFails(alarms.record(createdAlarm.getId()).get(), GrpcStatus.NOT_FOUND, createdAlarm.getId());
  }

  @Test
  void createsARecordOnlyWhenItIsAbsent() throws TimeoutException {
    Alarm createdAlarm = alarms.createIfAbsent(createAlarm("a1", "ledger")).save().await(TIMEOUT);

    assertThat(createdAlarm.getId()).isEqualTo("a1");
    assertThat(alarms.createIfAbsent(createAlarm("a1", "ledger")).save().await(TIMEOUT)).isNull();
    assertFails(alarms.create(createAlarm("a1", "ledger")).save(), GrpcStatus.ALREADY_EXISTS);
  }

  @Test
  void updatesARecordAsItWasRead() throws TimeoutException {
    Alarm read = createAlarm("a1");
    Alarm changedAlarm = alarms.update(read.toBuilder().setState(Alarm.State.ACKNOWLEDGED).setSignal("x").build(), "state")
        .save().await(TIMEOUT);

    assertThat(changedAlarm.getState()).isEqualTo(Alarm.State.ACKNOWLEDGED);
    assertThat(changedAlarm.getSignal()).isEqualTo("boiler/a1");
    assertFails(alarms.update(read).save(), GrpcStatus.ABORTED);
    assertFails(alarms.delete(read), GrpcStatus.ABORTED);
    assertThat(alarms.delete(changedAlarm).await(TIMEOUT)).isTrue();
    assertThat(alarms.delete(changedAlarm).await(TIMEOUT)).isFalse();
    assertFails(alarms.update(changedAlarm).save(), GrpcStatus.NOT_FOUND);
  }

  @Test
  void updatesARecordOrCreatesIt() throws TimeoutException {
    Alarm createdAlarm = alarms.upsert(createAlarm("a1", "ledger")).save().await(TIMEOUT);
    Alarm updatedAlarm = alarms.upsert(createAlarm("", "ledger").toBuilder().setSignal("boiler/a1").setState(
        Alarm.State.ACKNOWLEDGED).build(), "project_id", "signal").save().await(TIMEOUT);

    assertThat(updatedAlarm.getId()).isEqualTo(createdAlarm.getId());
    assertThat(updatedAlarm.getState()).isEqualTo(Alarm.State.ACKNOWLEDGED);
    assertThat(alarms.query().count().await(TIMEOUT)).isEqualTo(1);
  }

  @Test
  void startsOverWhenSomebodyElseSavedFirst() throws TimeoutException {
    createAlarm("a1");
    RecordReference<Alarm> record = alarms.record("a1");

    Future.all(Stream.generate(() -> record.update(read -> read.toBuilder().setOccurrenceCount(read.getOccurrenceCount()
        + 1).setEtag("stale").clearId().build())).limit(4).toList()).await(TIMEOUT);

    assertThat(record.get().await(TIMEOUT).getOccurrenceCount()).isEqualTo(4);
    assertFails(alarms.record("nobody").update(read -> read), GrpcStatus.NOT_FOUND);
  }

  @Test
  void updatesSingleFields() throws TimeoutException {
    createAlarm("a1");
    Instant start = Instant.now();

    Alarm changedAlarm = alarms.record("a1").update().set("state", Alarm.State.ACKNOWLEDGED).time("acknowledge_time").setNow()
        .number("occurrence_count").increment(3).save().await(TIMEOUT);

    assertThat(changedAlarm.getState()).isEqualTo(Alarm.State.ACKNOWLEDGED);
    assertThat(changedAlarm.getOccurrenceCount()).isEqualTo(3);
    assertThat(alarms.record("a1").update().number("occurrence_count").decrement(1).save().await(TIMEOUT)
        .getOccurrenceCount()).isEqualTo(2);
    assertThat(toInstant(changedAlarm.getAcknowledgeTime())).isBetween(start.minusSeconds(5), Instant.now().plusSeconds(5));
    assertThat(alarms.record("a1").update().unset("acknowledge_time").save().await(TIMEOUT).hasAcknowledgeTime())
        .isFalse();
    assertFails(alarms.record("a2").update().set("signal", "x").save(), GrpcStatus.NOT_FOUND);
  }

  @Test
  void setsAndClearsTheFieldsOfANewRecord() throws TimeoutException {
    Alarm createdAlarm = alarms.create(createAlarm("a1", "ledger").toBuilder().setOccurrenceCount(5).build()).set("signal", "x")
        .unset("occurrence_count").save().await(TIMEOUT);

    assertThat(createdAlarm.getSignal()).isEqualTo("x");
    assertThat(createdAlarm.getOccurrenceCount()).isZero();
    assertFails(alarms.create(createAlarm("a2", "ledger")).number("occurrence_count").increment(1).save(),
        GrpcStatus.INVALID_ARGUMENT, "'occurrence_count'", "new record");
    assertThat(alarms.query().count().await(TIMEOUT)).isEqualTo(1);
  }

  @Test
  void setsAFieldOfAnUpdateOnTopOfTheOnesItNames() throws TimeoutException {
    Alarm read = createAlarm("a1");

    Alarm changedAlarm = alarms.update(read.toBuilder().setState(Alarm.State.ACKNOWLEDGED).setProjectId("x").build(), "state")
        .set("signal", "y").number("occurrence_count").increment(2).save().await(TIMEOUT);

    assertThat(changedAlarm.getState()).isEqualTo(Alarm.State.ACKNOWLEDGED);
    assertThat(changedAlarm.getProjectId()).isEqualTo("ledger");
    assertThat(changedAlarm.getSignal()).isEqualTo("y");
    assertThat(changedAlarm.getOccurrenceCount()).isEqualTo(2);
  }

  @Test
  void neverMovesAnUpdateToAnotherRecord() throws TimeoutException {
    createAlarm("a1");
    Alarm other = createAlarm("a2");

    assertFails(alarms.record("a1").update().set("id", "a2").set("signal", "x").save(), GrpcStatus.INVALID_ARGUMENT,
        "'id'");

    assertThat(alarms.record("a2").get().await(TIMEOUT)).isEqualTo(other);
  }

  @Test
  void updatesAndDeletesTheRecordsOfAQuery() throws TimeoutException {
    createAlarm("a1");
    createAlarm("a2");
    createAlarm("a3");
    RecordQuery<Alarm> query = alarms.query().where("signal = {} OR signal = {}", "boiler/a1", "boiler/a2");

    assertThat(query.update().set("state", Alarm.State.ACKNOWLEDGED).save().await(TIMEOUT)).isEqualTo(2);
    assertThat(alarms.query().where("state = {}", Alarm.State.ACKNOWLEDGED).count().await(TIMEOUT)).isEqualTo(2);
    assertThat(query.delete().await(TIMEOUT)).isEqualTo(2);
    assertThat(getIds(alarms.query().page(10, "").await(TIMEOUT).records())).containsExactly("a3");
  }

  @Test
  void letsTheServiceComputeTheFieldsOfANewRecord() throws TimeoutException {
    Instant start = Instant.now();
    AlarmTransition transition = AlarmTransition.newBuilder().setProjectId("ledger").setAlarm("a1").setState(
        Alarm.State.CLEARED).build();

    AlarmTransition createdTransition = backend.collection(AlarmTransition.getDefaultInstance()).create(transition).time(
        "expire_time").setNowPlus(Duration.ofDays(7)).save().await(TIMEOUT);

    assertThat(toInstant(createdTransition.getExpireTime())).isBetween(start.plus(Duration.ofDays(7)).minusSeconds(5),
        Instant.now()
            .plus(Duration.ofDays(7)).plusSeconds(5));
  }

  @Test
  void readsPagesAndStreams() throws TimeoutException {
    for (int part = 0; part < 3; part++) {
      int firstNumber = part * 150;
      backendBatch(firstNumber, firstNumber + 150);
    }
    RecordQuery<Alarm> query = alarms.query().where("project_id = {}", "ledger").orderBy("signal desc");

    RecordPage<Alarm> firstPage = query.page(2, "").await(TIMEOUT);
    RecordPage<Alarm> secondPage = query.page(2, firstPage.nextToken()).await(TIMEOUT);

    assertThat(getIds(firstPage.records())).containsExactly("a449", "a448");
    assertThat(getIds(secondPage.records())).containsExactly("a447", "a446");
    assertThat(query.first().await(TIMEOUT).getId()).isEqualTo("a449");
    assertThat(alarms.query().where("signal = {}", "none").first().await(TIMEOUT)).isNull();
    assertThat(query.stream().collect(Collectors.toList()).await(TIMEOUT)).hasSize(450).extracting(Alarm::getId)
        .doesNotHaveDuplicates().startsWith("a449", "a448", "a447").endsWith("a000");
    assertFails(alarms.query().page(0, ""), GrpcStatus.INVALID_ARGUMENT);
    assertFails(alarms.query().where("nothing = {}", 1).count(), GrpcStatus.INVALID_ARGUMENT, "nothing");
  }

  private void backendBatch(int from, int to) throws TimeoutException {
    Batch batch = backend.batch();
    IntStream.range(from, to).mapToObj("a%03d"::formatted).forEach(id -> batch.add(alarms.create(createAlarm(id, "ledger"))));
    batch.send().await(TIMEOUT);
  }

  @Test
  void streamsOnlyWhatItsReaderAsksFor() throws TimeoutException {
    createAlarm("a1");
    createAlarm("a2");
    List<String> read = new ArrayList<>();
    ReadStream<Alarm> stream = alarms.query().stream().pause();
    Promise<Void> streamEnd = Promise.promise();
    Promise<Void> firstRecord = Promise.promise();
    stream.endHandler(streamEnd::complete).exceptionHandler(streamEnd::fail).handler(alarm -> {
      read.add(alarm.getId());
      firstRecord.tryComplete();
    });

    stream.fetch(1);
    firstRecord.future().await(TIMEOUT);
    assertThat(read).containsExactly("a1");
    stream.resume();
    streamEnd.future().await(TIMEOUT);

    assertThat(read).containsExactly("a1", "a2");
  }

  @Test
  void failsAStreamThatTheServiceRefuses() throws TimeoutException {
    assertFails(alarms.query().where("nothing = {}", 1).stream().collect(Collectors.toList()),
        GrpcStatus.INVALID_ARGUMENT, "nothing");
    assertThat(alarms.query().stream().collect(Collectors.toList()).await(TIMEOUT)).isEmpty();
    connection.close().await(TIMEOUT);

    assertThat(catchThrowable(() -> alarms.query().stream().collect(Collectors.toList()).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessageContaining("closed");
  }

  @Test
  void refusesAFieldThatDoesNotFit() {
    WriteRequest<Alarm> update = alarms.record("a1").update();

    assertThatIllegalArgumentException().isThrownBy(() -> update.set("nothing", 1)).withMessageContaining("'nothing'");
    assertThatIllegalArgumentException().isThrownBy(() -> update.set("signal", 1)).withMessageContaining("'signal'");
    assertThatIllegalArgumentException().isThrownBy(() -> update.set("signal", null)).withMessageContaining("'signal'");
    assertThatIllegalArgumentException().isThrownBy(() -> update.number("signal")).withMessageContaining("not a number");
    assertThatIllegalArgumentException().isThrownBy(() -> update.string("state")).withMessageContaining("not a string");
    assertThatIllegalArgumentException().isThrownBy(() -> update.time("signal")).withMessageContaining("not a time");
    assertThatIllegalArgumentException().isThrownBy(() -> update.number("occurrence_count").increment(1.5))
        .withMessageContaining("whole numbers");
    assertThatIllegalArgumentException().isThrownBy(() -> alarms.record("a1").update().number("occurrence_count")
        .increment(1).number("occurrence_count").increment(1)).withMessageContaining("twice");
    assertThatIllegalArgumentException().isThrownBy(() -> alarms.update(createAlarm("a1", "ledger"), "nothing"))
        .withMessageContaining("'nothing'");
    assertThatIllegalStateException().isThrownBy(update::save).withMessageContaining("does not set a field");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> backend.batch().delete(backend.collection(StringValue.getDefaultInstance()), StringValue.of("x")))
        .withMessageContaining("'id'");
  }

  @Test
  void savesAWriteOnce() throws TimeoutException {
    WriteRequest<Alarm> write = alarms.create(createAlarm("a1", "ledger"));
    write.save().await(TIMEOUT);

    assertThatIllegalStateException().isThrownBy(write::save).withMessageContaining("already");
    assertThatIllegalStateException().isThrownBy(() -> backend.batch().add(write)).withMessageContaining("already");
  }

  @Test
  void savesEveryWriteOfABatchOrNone() throws TimeoutException {
    RecordCollection<Secret> secrets = backend.collection(Secret.getDefaultInstance());
    Alarm read = createAlarm("a1");
    RecordQuery<Project> activeProjects = projects.query().where("id = {} AND state = {}", "ledger", Project.State.ACTIVE);

    BatchResponse response = backend.batch().require(activeProjects).add(alarms.create(createAlarm("a2", "ledger")))
        .add(alarms.record(
            "a2").update().set("signal", "changed"))
        .add(alarms.createIfAbsent(createAlarm("a2", "ledger"))).delete(alarms, read).send()
        .await(TIMEOUT);

    assertThat(response.getRecords(alarms)).extracting(Alarm::getSignal).containsExactly("boiler/a2",
        "changed");
    assertThat(response.getRecords(backend.collection(Secret.getDefaultInstance()))).isEmpty();
    assertThat(response.getDeletedRecords(alarms)).containsExactly(read);
    projects.record("ledger").update().set("state", Project.State.ARCHIVED).save().await(TIMEOUT);
    assertFails(backend.batch().add(alarms.create(createAlarm("a3", "ledger"))).require(activeProjects).send(),
        GrpcStatus.FAILED_PRECONDITION);
    assertThat(getIds(alarms.query().page(10, "").await(TIMEOUT).records())).containsExactly("a2");
    assertThat(backend.batch().delete(alarms.query()).send().await(TIMEOUT).getDeletedRecords(alarms)).extracting(Alarm::getId)
        .containsExactly("a2");
    assertThat(secrets.query().count().await(TIMEOUT)).isZero();
  }

  @Test
  void sendsABatchOnce() throws TimeoutException {
    Batch batch = backend.batch();

    assertThat(batch.send().await(TIMEOUT).getRecords(alarms)).isEmpty();

    assertThatIllegalStateException().isThrownBy(batch::send).withMessageContaining("already");
  }

  @Test
  void returnsRecordsThatAreLargerThanAMessageUsuallyIs() throws TimeoutException {
    String name = "x".repeat(200);
    for (int index = 0; index < 4; index++) {
      Batch batch = backend.batch();
      int start = index * 500;
      IntStream.range(start, start + 500).forEach(id -> batch.add(projects.create(createProject("p" + id).toBuilder()
          .setDisplayName(name).build())));
      batch.send().await(TIMEOUT);
    }

    assertThat(projects.query().page(1_000, "").await(TIMEOUT).records()).hasSize(1_000);
  }
}
