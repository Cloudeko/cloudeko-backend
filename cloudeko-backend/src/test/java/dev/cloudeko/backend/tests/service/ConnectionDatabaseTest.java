package dev.cloudeko.backend.tests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.awaitility.Awaitility.await;

import com.google.protobuf.Any;
import com.google.protobuf.util.Durations;
import dev.cloudeko.backend.api.v1.AcknowledgeEventRequest;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Collection;
import dev.cloudeko.backend.api.v1.CollectionServiceGrpcClient;
import dev.cloudeko.backend.api.v1.ConnectRequest;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.CreateRecord;
import dev.cloudeko.backend.api.v1.DeleteCollectionRequest;
import dev.cloudeko.backend.api.v1.DisconnectRequest;
import dev.cloudeko.backend.api.v1.GetCollectionRequest;
import dev.cloudeko.backend.api.v1.GetRecordRequest;
import dev.cloudeko.backend.api.v1.GetStatusRequest;
import dev.cloudeko.backend.api.v1.GetSubjectRequest;
import dev.cloudeko.backend.api.v1.IssueServiceTokenRequest;
import dev.cloudeko.backend.api.v1.IssueTransactionTokenRequest;
import dev.cloudeko.backend.api.v1.ListCollectionsRequest;
import dev.cloudeko.backend.api.v1.ListRecordsRequest;
import dev.cloudeko.backend.api.v1.PasswordAnswer;
import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import dev.cloudeko.backend.api.v1.RunTriggerRequest;
import dev.cloudeko.backend.api.v1.SaveCollectionsRequest;
import dev.cloudeko.backend.api.v1.StartFlowRequest;
import dev.cloudeko.backend.api.v1.Subject;
import dev.cloudeko.backend.api.v1.TransactionContext;
import dev.cloudeko.backend.api.v1.TransactionToken;
import dev.cloudeko.backend.api.v1.TriggerServiceGrpcClient;
import dev.cloudeko.backend.api.v1.WatchRecordsRequest;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteRecordsRequest;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.tests.example.PlantDescriptors;
import io.vertx.core.file.FileSystemException;
import io.vertx.grpc.client.GrpcClientRequest;
import io.vertx.grpc.common.GrpcStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class ConnectionDatabaseTest extends ServiceDatabaseTest {

  private static final GetSubjectRequest WHO = GetSubjectRequest.getDefaultInstance();
  private static final String PROJECT = Project.getDescriptor().getFullName();

  private ConnectRequest createRequest(String service) {
    return ConnectRequest.newBuilder().setService(service).build();
  }

  private GrpcClientRequest<WatchRecordsRequest, WatchRecordsResponse> watch(Map<String, String> headers,
      List<WatchRecordsResponse> changes) throws TimeoutException {
    return client.stream(RecordServiceGrpcClient.WatchRecords, WatchRecordsRequest.newBuilder().setQuery(Query
        .newBuilder().setCollection(PROJECT)).build(), headers, change -> {
          if (!change.hasReady()) {
            changes.add(change);
          }
        }).await(TIMEOUT);
  }

  private Map<String, String> createHeaders(String token) {
    return Map.of("authorization", "Bearer " + token);
  }

  private String signInAnne() throws TimeoutException {
    savePeopleCollections();
    Any anne = Any.pack(User.newBuilder().setId("anne").setUsername("anne").build());
    call(RecordServiceGrpcClient.WriteRecords, WriteRecordsRequest.newBuilder().addWrites(Write.newBuilder().setCreate(
        CreateRecord.newBuilder().setRecord(anne).setPassword(PASSWORD))).build(), asService());
    AuthenticationFlow flow = call(AuthenticationServiceGrpcClient.StartFlow, StartFlowRequest.newBuilder().setDefinition(
        "sign-in").build(), asService());
    return call(AuthenticationServiceGrpcClient.ContinueFlow, ContinueFlowRequest.newBuilder().setId(flow.getId())
        .setRevision(flow.getRevision()).setPassword(PasswordAnswer.newBuilder().setIdentifier("anne").setPassword(
            PASSWORD))
        .build(), asService()).getTokens().getAccessToken();
  }

  private Throwable getFailure(GrpcClientRequest<?, ?> call) {
    return Assertions.catchThrowable(() -> client.end(call).await(TIMEOUT));
  }

  @Test
  void tellsItsVersionToEverybody() throws TimeoutException {
    assertThat(call(RecordServiceGrpcClient.GetStatus, GetStatusRequest.getDefaultInstance(), Map.of()).getVersion())
        .isNotEmpty().doesNotContain("$");
  }

  @ParameterizedTest
  @ValueSource(ints = { -1, 9, 86_401 })
  void refusesAnIdleTimeoutOutOfItsRange(int seconds) {
    assertFails(RecordServiceGrpcClient.Connect, createRequest("alarm").toBuilder().setIdleTimeout(Durations
        .fromSeconds(seconds)).build(), Map.of(), GrpcStatus.INVALID_ARGUMENT, "'idle_timeout'");
  }

  @Test
  void needsAConnectionForEveryOtherCall() throws TimeoutException {
    Map<String, String> connection = asService();
    assertThat(call(RecordServiceGrpcClient.GetSubject, WHO, connection)).isEqualTo(Subject.getDefaultInstance());

    call(RecordServiceGrpcClient.Disconnect, DisconnectRequest.getDefaultInstance(), connection);

    assertFails(RecordServiceGrpcClient.GetSubject, WHO, connection, GrpcStatus.UNAUTHENTICATED, "Connect again");
    assertFails(RecordServiceGrpcClient.GetSubject, WHO, Map.of(), GrpcStatus.UNAUTHENTICATED, "Connect first");
    assertFails(RecordServiceGrpcClient.GetSubject, WHO, Map.of("authorization", "Bearer x"),
        GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void actsAsWhoeverTheBearerTokenBelongsTo() throws TimeoutException {
    String accessToken = signInAnne();
    TransactionToken transaction = call(AuthenticationServiceGrpcClient.IssueTransactionToken,
        IssueTransactionTokenRequest.newBuilder().setAccessToken(accessToken).setContext(TransactionContext.newBuilder()
            .setTransaction("t-1")).build(),
        asService());

    Subject service = call(RecordServiceGrpcClient.GetSubject, WHO, asService());
    Subject session = call(RecordServiceGrpcClient.GetSubject, WHO, createHeaders(accessToken));
    Subject subject = call(RecordServiceGrpcClient.GetSubject, WHO, createHeaders(transaction.getToken()));

    assertThat(service).isEqualTo(Subject.getDefaultInstance());
    assertThat(session.getAccount()).isEqualTo("anne");
    assertThat(session.getTransaction()).isEmpty();
    assertThat(subject.getAccount()).isEqualTo("anne");
    assertThat(subject.getTransaction()).isEqualTo("t-1");
    assertThat(subject.getSession()).isEqualTo(session.getSession());
  }

  @ParameterizedTest
  @ValueSource(strings = { "", "x", ".", "a.b.c", "W10.e30.x", "bnVsbA.e30.x", "e30.e30.x", "eyJ0eXAiOjF9.e30.x",
      "eyJ0eXAiOiJKV1QifQ.e30.x",
      "eyJ0eXAiOiJhdCtqd3QifQ.e30.x", "eyJ0eXAiOiJ0eG50b2tlbitqd3QifQ.e30.x" })
  void refusesATokenThatNobodyGaveOut(String token) {
    assertFails(RecordServiceGrpcClient.GetSubject, WHO, createHeaders(token), GrpcStatus.UNAUTHENTICATED);
    assertFails(CollectionServiceGrpcClient.ListCollections, ListCollectionsRequest.getDefaultInstance(), createHeaders(token),
        GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void refusesAServiceTokenAsTheTokenOfAConnection() throws TimeoutException {
    Map<String, String> token = createHeaders(call(AuthenticationServiceGrpcClient.IssueServiceToken, IssueServiceTokenRequest
        .getDefaultInstance(), asService()).getToken());

    assertFails(RecordServiceGrpcClient.GetSubject, WHO, token, GrpcStatus.UNAUTHENTICATED, "token of a service");
    assertFails(CollectionServiceGrpcClient.ListCollections, ListCollectionsRequest.getDefaultInstance(), token,
        GrpcStatus.UNAUTHENTICATED, "token of a service");
  }

  @Test
  void refusesAnotherSchemeThanBearer() throws TimeoutException {
    String token = connect("alarm").get("authorization").substring("Bearer ".length());

    assertFails(RecordServiceGrpcClient.GetSubject, WHO, Map.of("authorization", "Basic " + token),
        GrpcStatus.UNAUTHENTICATED, "'authorization: Bearer'");
    assertFails(RecordServiceGrpcClient.GetSubject, WHO, Map.of("authorization", token), GrpcStatus.UNAUTHENTICATED,
        "'authorization: Bearer'");
  }

  @Test
  void reachesEveryCollectionAsAnyService() throws TimeoutException {
    create(createProject("ledger"));
    GetRecordRequest request = GetRecordRequest.newBuilder().setCollection(PROJECT).setId("ledger").build();
    Map<String, String> other = connect("history");

    assertThat(read(call(RecordServiceGrpcClient.GetRecord, request, asService()).getRecord(), Project.class).getId())
        .isEqualTo("ledger");
    assertThat(read(call(RecordServiceGrpcClient.GetRecord, request, other).getRecord(), Project.class).getId())
        .isEqualTo("ledger");
  }

  @Test
  void refusesARequestThatIsTooLarge() throws TimeoutException {
    assertFails(RecordServiceGrpcClient.WriteRecords,
        createWriteRequest(createProject("ledger").toBuilder().setDisplayName("x".repeat(
            11 << 20)).build()),
        asService(), GrpcStatus.RESOURCE_EXHAUSTED);
  }

  @Test
  void endsAWatchThatIsCancelled() throws TimeoutException {
    List<WatchRecordsResponse> changes = new CopyOnWriteArrayList<>();
    create(createProject("ledger"));
    GrpcClientRequest<WatchRecordsRequest, WatchRecordsResponse> watch = watch(asService(), changes);
    await().atMost(TIMEOUT).until(() -> changes.size() == 1);

    create(createProject("orders"));
    await().atMost(TIMEOUT).until(() -> changes.size() == 2);
    watch.cancel();
    getFailure(watch);
    create(createProject("stock"));

    assertThat(changes).hasSize(2);
  }

  @Test
  void endsAWatchWithItsConnection() throws TimeoutException {
    Map<String, String> connection = asService();
    List<WatchRecordsResponse> changes = new CopyOnWriteArrayList<>();
    create(createProject("ledger"));
    GrpcClientRequest<WatchRecordsRequest, WatchRecordsResponse> watch = watch(connection, changes);
    await().atMost(TIMEOUT).until(() -> changes.size() == 1);

    call(RecordServiceGrpcClient.Disconnect, DisconnectRequest.getDefaultInstance(), connection);

    assertFailure(getFailure(watch), GrpcStatus.UNAUTHENTICATED, "Connect again");
  }

  @Test
  void refusesAWatchWithoutAToken() throws TimeoutException {
    assertFailure(getFailure(watch(Map.of(), new CopyOnWriteArrayList<>())), GrpcStatus.UNAUTHENTICATED,
        "Connect first");
  }

  @ParameterizedTest
  @ValueSource(strings = { "", "Alarm", "1alarm", "alarm--log", "alarm-", "alarm_log", "public", "dbo", "pg-catalog",
      "db-owner", "information-schema", "a-name-that-is-longer-than-forty-characters" })
  void refusesAServiceNameThatIsNoSchemaName(String name) {
    assertFails(RecordServiceGrpcClient.Connect, createRequest(name), Map.of(), GrpcStatus.INVALID_ARGUMENT, "'service'");
  }

  @Test
  void letsNoAccountDoWhatOnlyAServiceCan() throws TimeoutException {
    Map<String, String> anne = createHeaders(signInAnne());

    assertFails(CollectionServiceGrpcClient.ListCollections, ListCollectionsRequest.getDefaultInstance(), anne,
        GrpcStatus.PERMISSION_DENIED, "Only a service");
    assertFails(CollectionServiceGrpcClient.SaveCollections, SaveCollectionsRequest.newBuilder().addAllCollections(
        new PlantDescriptors().toCollections()).build(), anne, GrpcStatus.PERMISSION_DENIED, "Only a service");
    assertFails(CollectionServiceGrpcClient.GetCollection, GetCollectionRequest.newBuilder().setName(PROJECT).build(), anne,
        GrpcStatus.PERMISSION_DENIED, "Only a service");
    assertFails(CollectionServiceGrpcClient.DeleteCollection, DeleteCollectionRequest.newBuilder().setName(PROJECT).build(),
        anne, GrpcStatus.PERMISSION_DENIED, "Only a service");
    assertFails(TriggerServiceGrpcClient.RunTrigger, RunTriggerRequest.newBuilder().setCollection(
        "example.plant.v1.Alarm").setTrigger("publish").build(), anne, GrpcStatus.PERMISSION_DENIED, "Only a service");
    assertFails(TriggerServiceGrpcClient.AcknowledgeEvent, AcknowledgeEventRequest.getDefaultInstance(), anne,
        GrpcStatus.PERMISSION_DENIED, "Only a service");
    assertFails(AuthenticationServiceGrpcClient.IssueServiceToken, IssueServiceTokenRequest.getDefaultInstance(), anne,
        GrpcStatus.PERMISSION_DENIED, "Only a service");
    assertFails(RecordServiceGrpcClient.Disconnect, DisconnectRequest.getDefaultInstance(), anne,
        GrpcStatus.PERMISSION_DENIED, "Only a service");
  }

  @Test
  void returnsTheCollectionsAsTheirServicesSavedThem() throws TimeoutException {
    savePeopleCollections();

    List<Collection> collections = call(CollectionServiceGrpcClient.ListCollections, ListCollectionsRequest
        .getDefaultInstance(), asService()).getCollectionsList();
    Collection project = call(CollectionServiceGrpcClient.GetCollection, GetCollectionRequest.newBuilder().setName(
        PROJECT).build(), asService());

    assertThat(collections).extracting(Collection::getName).containsExactly("example.people.v1.User",
        "example.plant.v1.Alarm", "example.plant.v1.AlarmTransition", PROJECT, "example.plant.v1.Secret");
    assertThat(new PlantDescriptors().toCollections()).extracting(Collection::toByteString).contains(project
        .toByteString());
  }

  @Test
  void refusesACollectionThatNoServiceHas() throws TimeoutException {
    assertFails(CollectionServiceGrpcClient.GetCollection, GetCollectionRequest.newBuilder().setName("alarms").build(),
        asService(), GrpcStatus.NOT_FOUND, "'alarms'");
    assertFails(CollectionServiceGrpcClient.DeleteCollection, DeleteCollectionRequest.newBuilder().setName("alarms")
        .build(), asService(), GrpcStatus.NOT_FOUND, "'alarms'");
  }

  @Test
  void refusesARootKeyThatTheDatabaseWasNotCreatedWith() throws Exception {
    Path rootKey = directory.resolve("data").resolve("root-key.json");
    byte[] createdKey = Files.readAllBytes(rootKey);
    stop();
    Files.delete(rootKey);

    Throwable failure = catchThrowable(this::start);

    assertThat(failure).isInstanceOf(FileSystemException.class).hasMessageContaining("'" + rootKey + "'");
    Files.write(rootKey, createdKey);
    start();
    assertThat(connect("alarm")).isNotEmpty();
  }

  @Test
  void closesItsDatabaseConnectionsWhenItStops() throws TimeoutException {
    call(RecordServiceGrpcClient.ListRecords, ListRecordsRequest.newBuilder().setQuery(Query.newBuilder().setCollection(
        "example.plant.v1.Project")).setPageSize(10).build(), asService());

    stop();

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(testDatabase().countConnections(vertx, options
        .getDatabase())).isZero());
  }

  @Test
  void keepsEverythingAcrossARestart() throws Exception {
    create(createProject("ledger"));
    Map<String, String> connection = asService();

    stop();
    assertThat(Path.of(options.getSocket())).doesNotExist();
    Files.createFile(Path.of(options.getSocket()));
    start();

    assertFails(RecordServiceGrpcClient.GetSubject, WHO, connection, GrpcStatus.UNAUTHENTICATED);
    assertThat(read(call(RecordServiceGrpcClient.GetRecord, GetRecordRequest.newBuilder().setCollection(PROJECT).setId(
        "ledger").build(), asService()).getRecord(), Project.class).getId()).isEqualTo("ledger");
  }
}
