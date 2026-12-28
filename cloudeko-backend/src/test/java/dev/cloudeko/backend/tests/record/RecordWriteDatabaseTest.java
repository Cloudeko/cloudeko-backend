package dev.cloudeko.backend.tests.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.awaitility.Awaitility.await;

import com.google.protobuf.ByteString;
import com.google.protobuf.Duration;
import com.google.protobuf.Timestamp;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.FieldTransform;
import dev.cloudeko.backend.api.v1.ListRecordsRequest;
import dev.cloudeko.backend.api.v1.ListRecordsResponse;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse.ChangeCase;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.connection.internal.ServiceName;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.AlarmTransition;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.Secret;
import dev.cloudeko.backend.storage.v1.EventEntity;
import dev.cloudeko.data.Table;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class RecordWriteDatabaseTest extends RecordDatabaseTest {

  private static final Secret SECRET = Secret.newBuilder().setId("s1").setProjectId("ledger").setCiphertext(ByteString
      .copyFromUtf8("sealed")).build();

  private FieldTransform increment(String field, long amount) {
    return FieldTransform.newBuilder().setField(field).setIncrement(amount).build();
  }

  private FieldTransform createNowTransform(String field, long seconds) {
    return FieldTransform.newBuilder().setField(field).setNowPlus(Duration.newBuilder().setSeconds(seconds)).build();
  }

  private AlarmTransition createTransition(String id, long secondsLeft) {
    return AlarmTransition.newBuilder().setId(id).setProjectId("ledger").setAlarm("a1").setExpireTime(Timestamp
        .newBuilder().setSeconds(clock.instant().getEpochSecond() + secondsLeft)).build();
  }

  private List<EventEntity> listEvents() throws TimeoutException {
    Table<EventEntity> events = database.table(EventEntity.getDefaultInstance());
    return events.list(events.query().orderBy("sequence")).await(TIMEOUT);
  }

  @Test
  void returnsANewRecordAsItIsStored() throws TimeoutException {
    createProject("ledger");

    Alarm alarm = writeAlarm(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setState(Alarm.State.ACTIVE).build()));

    assertThat(alarm.getEtag()).hasSize(22);
    assertThat(alarm.hasCreateTime()).isTrue();
    assertThat(getAlarm("a1")).isEqualTo(alarm);
  }

  @Test
  void generatesAnIdForARecordWithoutOne() throws TimeoutException {
    createProject("ledger");

    Alarm alarm = writeAlarm(ALARM_SERVICE, create(NEW_ALARM.toBuilder().clearId().build()));

    assertThat(UUID.fromString(alarm.getId())).hasToString(alarm.getId());
  }

  @Test
  void refusesARecordWithTheSameId() throws TimeoutException {
    createProject("ledger");

    assertFailure(failWrite(ALARM_SERVICE, create(Project.newBuilder().setId("ledger").build())),
        GrpcStatus.ALREADY_EXISTS);
  }

  @Test
  void refusesARecordWithTheSameUniqueFields() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(NEW_ALARM));

    assertFailure(failWrite(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setId("a2").build())), GrpcStatus.ALREADY_EXISTS);
  }

  @Test
  void refusesAResourceWhoseIdNoGrantCanName() {
    assertFailure(failWrite(ALARM_SERVICE, create(Project.newBuilder().setId("a:b").build())),
        GrpcStatus.INVALID_ARGUMENT, "'id'");
  }

  @Test
  void refusesAMessageThatNobodyPushed() {
    assertFailure(failWrite(ALARM_SERVICE, create(Timestamp.getDefaultInstance())), GrpcStatus.NOT_FOUND,
        "'google.protobuf.Timestamp'");
  }

  @ParameterizedTest
  @CsvSource({ "253402300800, 0", "-62135596801, 0", "9223372036854775807, 0", "0, -1", "0, 1000000000" })
  void refusesATimeOutsideTheYearsOfATimestamp(long seconds, int nanos) throws TimeoutException {
    createProject("ledger");
    Timestamp time = Timestamp.newBuilder().setSeconds(seconds).setNanos(nanos).build();

    Throwable failure = failWrite(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setAcknowledgeTime(time).build()));

    assertFailure(failure, GrpcStatus.INVALID_ARGUMENT, "'acknowledge_time'");
  }

  @ParameterizedTest
  @ValueSource(longs = { 253402300799L, -62135596800L })
  void takesTheFirstAndTheLastTimeOfATimestamp(long seconds) throws TimeoutException {
    createProject("ledger");
    Timestamp time = Timestamp.newBuilder().setSeconds(seconds).build();

    writeAlarm(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setAcknowledgeTime(time).build()));

    assertThat(getAlarm("a1").getAcknowledgeTime()).isEqualTo(time);
  }

  @Test
  void keepsOrRefusesATextWithANulCharacter() throws TimeoutException {
    createProject("ledger");

    Throwable failure = failWrite(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setAcknowledgedBy("an\0ne").build()));

    if (failure == null) {
      assertThat(getAlarm("a1").getAcknowledgedBy()).isEqualTo("an\0ne");
    } else {
      assertFailure(failure, GrpcStatus.INVALID_ARGUMENT, "character");
    }
  }

  @Test
  void createsARecordOnlyWhenItIsAbsent() throws TimeoutException {
    createProject("ledger");

    List<WriteResponse> responses = write(ALARM_SERVICE, createIfAbsent(NEW_ALARM), createIfAbsent(NEW_ALARM), createIfAbsent(
        NEW_ALARM.toBuilder().setId("a2").build()),
        createIfAbsent(NEW_ALARM.toBuilder().setId("a3").setSignal("other")
            .build()));

    assertThat(responses).extracting(WriteResponse::getCount).containsExactly(1L, 0L, 0L, 1L);
    assertThat(listAlarms(ALARM_SERVICE, "")).containsExactly("a1", "a3");
    assertThat(listEvents()).extracting(EventEntity::getRecordId).containsExactly("a1", "a3");
  }

  @Test
  void updatesOnlyTheNamedFields() throws TimeoutException {
    createProject("ledger");
    Alarm alarm = writeAlarm(ALARM_SERVICE, create(NEW_ALARM));

    Alarm updatedAlarm = writeAlarm(ALARM_SERVICE, update(Alarm.newBuilder().setId("a1").setAcknowledgedBy("anne").setSignal(
        "ignored").build(), "acknowledged_by"));

    assertThat(updatedAlarm.getAcknowledgedBy()).isEqualTo("anne");
    assertThat(updatedAlarm.getSignal()).isEqualTo("boiler/temp");
    assertThat(updatedAlarm.getEtag()).isNotEqualTo(alarm.getEtag());
    assertThat(updatedAlarm.getCreateTime()).isEqualTo(alarm.getCreateTime());
  }

  @Test
  void updatesEveryFieldOfARecordThatWasRead() throws TimeoutException {
    createProject("ledger");
    Alarm alarm = writeAlarm(ALARM_SERVICE, create(NEW_ALARM));

    Alarm updatedAlarm = writeAlarm(ALARM_SERVICE, update(alarm.toBuilder().setState(Alarm.State.ACKNOWLEDGED).build(), "*"));

    assertThat(updatedAlarm.toBuilder().setEtag("").clearUpdateTime().build()).isEqualTo(alarm.toBuilder().setEtag("")
        .clearUpdateTime().setState(Alarm.State.ACKNOWLEDGED).build());
  }

  @Test
  void refusesAnUpdateOfARecordThatChangedSince() throws TimeoutException {
    createProject("ledger");
    Alarm alarm = writeAlarm(ALARM_SERVICE, create(NEW_ALARM));
    write(ALARM_SERVICE, update(alarm.toBuilder().setAcknowledgedBy("anne").build(), "*"));

    Throwable failure = failWrite(ALARM_SERVICE, update(alarm.toBuilder().setAcknowledgedBy("bob").build(), "*"));

    assertFailure(failure, GrpcStatus.ABORTED, "'a1'");
    assertThat(getAlarm("a1").getAcknowledgedBy()).isEqualTo("anne");
  }

  @Test
  void refusesAnUpdateOfAMissingRecord() {
    assertFailure(failWrite(ALARM_SERVICE, update(NEW_ALARM, "signal")), GrpcStatus.NOT_FOUND, "'a1'");
  }

  @Test
  void refusesFieldsThatACallCannotWrite() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(NEW_ALARM));

    assertFailure(failWrite(ALARM_SERVICE, update(NEW_ALARM, "id")), GrpcStatus.INVALID_ARGUMENT, "'id'");
    assertFailure(failWrite(ALARM_SERVICE, update(NEW_ALARM, "update_time")), GrpcStatus.INVALID_ARGUMENT,
        "'update_time'");
    assertFailure(failWrite(ALARM_SERVICE, update(NEW_ALARM, "colour")), GrpcStatus.INVALID_ARGUMENT, "'colour'");
    assertFailure(failWrite(ALARM_SERVICE, update(NEW_ALARM)), GrpcStatus.INVALID_ARGUMENT, "'fields'");
  }

  @Test
  void computesTheFieldsThatACallLeavesToIt() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(NEW_ALARM, createNowTransform("acknowledge_time", -60)));

    Alarm createdAlarm = getAlarm("a1");
    Alarm updatedAlarm = writeAlarm(ALARM_SERVICE, transform(NEW_ALARM, increment("occurrence_count", 5), createNowTransform(
        "acknowledge_time", 0)));

    Instant now = clock.instant();
    assertThat(createdAlarm.getAcknowledgeTime().getSeconds()).isEqualTo(now.getEpochSecond() - 60);
    assertThat(updatedAlarm.getAcknowledgeTime().getSeconds()).isEqualTo(now.getEpochSecond());
    assertThat(updatedAlarm.getOccurrenceCount()).isEqualTo(5);
  }

  @Test
  void countsEveryIncrementMadeAtTheSameTime() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(NEW_ALARM));

    Future.join(IntStream.range(0, 10).mapToObj(_ -> records.write(ALARM_SERVICE, List.of(transform(NEW_ALARM, increment(
        "occurrence_count", 2))))).toList()).await(TIMEOUT);

    assertThat(getAlarm("a1").getOccurrenceCount()).isEqualTo(20);
  }

  @Test
  void refusesTransformsThatDoNotFitTheField() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setOccurrenceCount(1).build()));
    FieldTransform subject = FieldTransform.newBuilder().setField("acknowledged_by").setSubject(com.google.protobuf.Empty
        .getDefaultInstance()).build();

    assertFailure(failWrite(ALARM_SERVICE, transform(NEW_ALARM, subject)), GrpcStatus.FAILED_PRECONDITION,
        "'acknowledged_by'");
    assertFailure(failWrite(ALARM_SERVICE, transform(NEW_ALARM, increment("occurrence_count", 1), increment(
        "occurrence_count", 1))), GrpcStatus.INVALID_ARGUMENT, "'occurrence_count'", "more than one");
    assertFailure(failWrite(ALARM_SERVICE,
        create(NEW_ALARM, createNowTransform("acknowledge_time", 1), createNowTransform("acknowledge_time",
            2))),
        GrpcStatus.INVALID_ARGUMENT, "'acknowledge_time'", "more than one");
    assertFailure(failWrite(ALARM_SERVICE, transform(NEW_ALARM, increment("signal", 1))), GrpcStatus.INVALID_ARGUMENT,
        "'signal'");
    assertFailure(failWrite(ALARM_SERVICE, transform(NEW_ALARM, createNowTransform("occurrence_count", 1))),
        GrpcStatus.INVALID_ARGUMENT, "'occurrence_count'");
    assertFailure(failWrite(ALARM_SERVICE, transform(NEW_ALARM, increment("occurrence_count", Integer.MAX_VALUE))),
        GrpcStatus.OUT_OF_RANGE, "'occurrence_count'");
    assertFailure(failWrite(ALARM_SERVICE, transform(NEW_ALARM, createNowTransform("acknowledge_time", 300_000_000_000L))),
        GrpcStatus.INVALID_ARGUMENT, "9999");
  }

  @Test
  void upsertsByTheUniqueFields() throws TimeoutException {
    createProject("ledger");

    Alarm createdAlarm = writeAlarm(ALARM_SERVICE, upsert(NEW_ALARM.toBuilder().clearId().build(), "project_id", "signal"));
    Alarm updatedAlarm = writeAlarm(ALARM_SERVICE, upsert(NEW_ALARM.toBuilder().clearId().setAcknowledgedBy("anne").build(),
        "project_id", "signal"));

    assertThat(updatedAlarm.getId()).isEqualTo(createdAlarm.getId());
    assertThat(updatedAlarm.getAcknowledgedBy()).isEqualTo("anne");
    assertThat(listAlarms(ALARM_SERVICE, "")).containsExactly(createdAlarm.getId());
  }

  @Test
  void refusesAnUpsertByFieldsWithoutAUniqueIndex() throws TimeoutException {
    createProject("ledger");

    assertFailure(failWrite(ALARM_SERVICE, upsert(NEW_ALARM, "signal")), GrpcStatus.INVALID_ARGUMENT, "'signal'");
  }

  @Test
  void createsOneRecordWhenUpsertsRunAtTheSameTime() throws TimeoutException {
    createProject("ledger");

    Future.join(IntStream.range(0, 8).mapToObj(_ -> records.write(ALARM_SERVICE, List.of(upsert(NEW_ALARM.toBuilder()
        .clearId().build(), "project_id", "signal")))).toList()).await(TIMEOUT);

    assertThat(listAlarms(ALARM_SERVICE, "")).hasSize(1);
  }

  @Test
  void deletesARecordOnce() throws TimeoutException {
    createProject("ledger");
    Alarm alarm = writeAlarm(ALARM_SERVICE, create(NEW_ALARM));

    assertFailure(failWrite(ALARM_SERVICE, delete(alarm, "a1", "other")), GrpcStatus.ABORTED);
    assertThat(write(ALARM_SERVICE, delete(alarm, "a1", alarm.getEtag())).getFirst().getCount()).isEqualTo(1);
    assertThat(write(ALARM_SERVICE, delete(alarm, "a1", "")).getFirst().getCount()).isZero();
    Throwable failure = catchThrowable(() -> getAlarm("a1"));

    assertFailure(failure, GrpcStatus.NOT_FOUND, "'a1'");
  }

  @Test
  void deletesTheRecordsThatDependOnADeletedOne() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(NEW_ALARM), create(SECRET));

    write(ALARM_SERVICE, delete(Project.getDefaultInstance(), "ledger", ""));

    assertThat(listAlarms(ALARM_SERVICE, "")).isEmpty();
    assertThat(listSecrets()).isEmpty();
    assertThat(listProjects(ALARM_SERVICE)).isEmpty();
    assertThat(listEvents()).last().satisfies(event -> {
      assertThat(event.getRecordId()).isEqualTo("a1");
      assertThat(event.hasAfter()).isFalse();
      assertThat(event.hasBefore()).isTrue();
    });
  }

  @Test
  void savesNothingOfABatchThatFails() throws TimeoutException {
    createProject("ledger");

    Throwable failure = failWrite(ALARM_SERVICE, create(NEW_ALARM), create(SECRET), create(SECRET));

    assertFailure(failure, GrpcStatus.ALREADY_EXISTS);
    assertThat(listAlarms(ALARM_SERVICE, "")).isEmpty();
    assertThat(listEvents()).isEmpty();
  }

  @Test
  void requiresARecordForABatch() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, require(Project.getDefaultInstance(), "id = \"ledger\" AND state = ACTIVE"), create(SECRET));

    Throwable failure = failWrite(ALARM_SERVICE, require(Project.getDefaultInstance(),
        "id = \"ledger\" AND state = ARCHIVED"), create(SECRET.toBuilder().setId("s2").build()));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "state = ARCHIVED");
    assertThat(listSecrets()).containsExactly("s1");
  }

  @Test
  void keepsTheRulesOfTheMessage() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setState(Alarm.State.CLEARED).build()));
    createProject("closed");
    write(ALARM_SERVICE, update(Project.newBuilder().setId("closed").setState(Project.State.ARCHIVED).build(), "state"));

    assertFailure(failWrite(ALARM_SERVICE, create(SECRET.toBuilder().setProjectId("closed").build())),
        GrpcStatus.FAILED_PRECONDITION, "The project is archived.");
    assertFailure(failWrite(ALARM_SERVICE, update(NEW_ALARM, "signal")), GrpcStatus.FAILED_PRECONDITION,
        "A cleared alarm does not change.");
    assertFailure(failWrite(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setId("a2").setSignal("s").setOccurrenceCount(-1)
        .build())), GrpcStatus.INVALID_ARGUMENT, "check");
    assertFailure(failWrite(ALARM_SERVICE, create(SECRET.toBuilder().clearCiphertext().build())),
        GrpcStatus.INVALID_ARGUMENT, "'ciphertext'");
    assertFailure(failWrite(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setId("a2").setProjectId("missing").build())),
        GrpcStatus.FAILED_PRECONDITION, "reference");
  }

  @Test
  void updatesAndDeletesByFilter() throws TimeoutException {
    createProject("ledger");
    for (int i = 1; i <= 3; i++) {
      write(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setId("a" + i).setSignal("s" + i).build()));
    }

    WriteResponse updatedResponse = write(ALARM_SERVICE, updateMatching(Alarm.newBuilder().setAcknowledgedBy("anne").build(),
        "signal != \"s2\"", "acknowledged_by")).getFirst();
    WriteResponse deletedResponse = write(ALARM_SERVICE,
        deleteMatching(Alarm.getDefaultInstance(), "acknowledged_by = \"anne\""))
        .getFirst();

    assertThat(updatedResponse.getCount()).isEqualTo(2);
    assertThat(deletedResponse.getRecordsList()).extracting(record -> read(record, Alarm.getDefaultInstance()).getId())
        .containsExactly("a1", "a3");
    assertThat(listAlarms(ALARM_SERVICE, "")).containsExactly("a2");
  }

  @Test
  void leavesOutExpiredRecords() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(createTransition("t1", 60)), create(createTransition("t2", 600)));

    clock.add(java.time.Duration.ofSeconds(120));

    assertThat(listTransitions()).containsExactly("t2");
    assertThat(records.count(ALARM_SERVICE, createQuery(AlarmTransition
        .getDefaultInstance(), "")).await(TIMEOUT)).isEqualTo(1);
    assertFailure(failWrite(ALARM_SERVICE, update(createTransition("t1", 0), "alarm")), GrpcStatus.NOT_FOUND, "'t1'");
    assertThat(write(ALARM_SERVICE, delete(AlarmTransition.getDefaultInstance(), "t1", "")).getFirst().getCount())
        .isZero();
  }

  @Test
  void replacesAnExpiredRecordWithTheSameId() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(createTransition("t1", 60)));
    clock.add(java.time.Duration.ofSeconds(120));

    write(ALARM_SERVICE, create(createTransition("t1", 60)));

    assertThat(listTransitions()).containsExactly("t1");
  }

  @Test
  void changesTheRecordOfAWatchWhenItReplacesAnExpiredOne() throws TimeoutException {
    createProject("ledger");
    write(ALARM_SERVICE, create(createTransition("t1", 60)));
    List<ChangeCase> changes = new CopyOnWriteArrayList<>();
    onContext(() -> records.watch(ALARM_SERVICE, createQuery(AlarmTransition.getDefaultInstance(), "")).handler(
        response -> changes.add(response.getChangeCase())));
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(changes).containsExactly(ChangeCase.ADDED, ChangeCase.READY));
    clock.add(java.time.Duration.ofSeconds(120));

    write(ALARM_SERVICE, create(createTransition("t1", 60)));

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(changes).containsExactly(ChangeCase.ADDED, ChangeCase.READY,
        ChangeCase.CHANGED));
  }

  @Test
  void listsInPages() throws TimeoutException {
    createProject("ledger");
    for (int i = 1; i <= 3; i++) {
      write(ALARM_SERVICE, create(NEW_ALARM.toBuilder().setId("a" + i).setSignal("s" + i).build()));
    }
    ListRecordsRequest request = ListRecordsRequest.newBuilder().setQuery(createQuery(NEW_ALARM, "")).setOrderBy("signal desc")
        .setPageSize(2).build();

    ListRecordsResponse firstPage = records.list(ALARM_SERVICE, request).await(TIMEOUT);
    ListRecordsResponse secondPage = records.list(ALARM_SERVICE, request.toBuilder().setPageToken(firstPage.getNextPageToken())
        .build()).await(TIMEOUT);

    assertThat(firstPage.getRecordsList()).extracting(record -> read(record, NEW_ALARM).getId()).containsExactly("a3", "a2");
    assertThat(secondPage.getRecordsList()).extracting(record -> read(record, NEW_ALARM).getId()).containsExactly("a1");
    assertThat(secondPage.getNextPageToken()).isEmpty();
  }

  @Test
  void refusesListsThatItCannotRead() {
    ListRecordsRequest request = ListRecordsRequest.newBuilder().setQuery(createQuery(NEW_ALARM, "")).setPageSize(10).build();

    assertFailure(catchThrowable(() -> records.list(ALARM_SERVICE, request.toBuilder().setPageSize(0).build()).await(
        TIMEOUT)), GrpcStatus.INVALID_ARGUMENT, "'page_size'");
    assertFailure(catchThrowable(() -> records.list(ALARM_SERVICE, request.toBuilder().setPageToken("made-up").build())
        .await(TIMEOUT)), GrpcStatus.INVALID_ARGUMENT);
    assertFailure(catchThrowable(() -> list(ALARM_SERVICE, NEW_ALARM, "colour = 1")), GrpcStatus.INVALID_ARGUMENT);
    assertFailure(catchThrowable(() -> list(ALARM_SERVICE, NEW_ALARM, "signal = ")), GrpcStatus.INVALID_ARGUMENT);
  }

  @Test
  void letsAServiceReachTheCollectionsOfOthers() throws TimeoutException {
    User other = new ServiceName("config").toUser();
    createProject("ledger");

    write(other, create(NEW_ALARM));

    assertThat(listAlarms(other, "")).isEqualTo(listAlarms(ALARM_SERVICE, "")).hasSize(1);
    assertThat(list(other, ClientApplication.getDefaultInstance(), "")).isEmpty();
  }
}
