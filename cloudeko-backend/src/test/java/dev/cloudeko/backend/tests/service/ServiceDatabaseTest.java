package dev.cloudeko.backend.tests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.protobuf.Any;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import dev.cloudeko.backend.BackendService;
import dev.cloudeko.backend.BackendServiceOptions;
import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.IdentityOptions;
import dev.cloudeko.backend.RelyingPartyOptions;
import dev.cloudeko.backend.api.v1.CollectionServiceGrpcClient;
import dev.cloudeko.backend.api.v1.ConnectRequest;
import dev.cloudeko.backend.api.v1.CreateRecord;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import dev.cloudeko.backend.api.v1.SaveCollectionsRequest;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteRecordsRequest;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.tests.VertxTest;
import dev.cloudeko.backend.tests.database.TestDatabase;
import dev.cloudeko.backend.tests.example.ExampleDescriptors;
import dev.cloudeko.backend.tests.example.PeopleDescriptors;
import dev.cloudeko.backend.tests.example.PlantDescriptors;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.server.StatusException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

public abstract class ServiceDatabaseTest extends VertxTest {

  protected static final String PASSWORD = "correct horse";

  @TempDir
  protected Path directory;

  protected BackendServiceOptions options;
  GrpcTestClient client;

  private String deployment;

  protected abstract TestDatabase testDatabase();

  @BeforeEach
  void startService() throws TimeoutException {
    options = createOptions(testDatabase().createDatabase(vertx));
    client = new GrpcTestClient(vertx, options.getSocket());
    start();
    save("alarm", new PlantDescriptors());
  }

  @AfterEach
  void dropDatabase() throws TimeoutException {
    if (vertx.deploymentIDs().contains(deployment)) {
      stop();
    }
    testDatabase().dropDatabase(vertx, options.getDatabase());
  }

  private BackendServiceOptions createOptions(DatabaseOptions database) {
    String address = listenAddress();
    return new BackendServiceOptions().setDataDirectory(directory.resolve("data").toString()).setSocket(directory
        .resolve("backend.sock").toString()).setDatabase(database).setListen(address)
        .setIdentity(new IdentityOptions().setIssuer("http://" + address.replace(":0", ":9110")).setLoginUrl(
            "https://console.example.com/login").setRelyingParty(
                new RelyingPartyOptions().setId("example.com").setName(
                    "Plant").setOrigins(List.of("https://console.example.com"))));
  }

  protected void save(String service, ExampleDescriptors descriptors) throws TimeoutException {
    call(CollectionServiceGrpcClient.SaveCollections, SaveCollectionsRequest.newBuilder().addAllCollections(descriptors
        .toCollections()).build(), connect(service));
  }

  protected void savePeopleCollections() throws TimeoutException {
    save("people", new PeopleDescriptors());
  }

  protected String listenAddress() {
    return "127.0.0.1:0";
  }

  protected void start() throws TimeoutException {
    deployment = vertx.deployVerticle(BackendService.create(options)).await(TIMEOUT);
  }

  protected void stop() throws TimeoutException {
    vertx.undeploy(deployment).await(TIMEOUT);
  }

  protected <Request, Response> Response call(ServiceMethod<Response, Request> method, Request request,
      Map<String, String> headers) throws TimeoutException {
    return client.call(method, request, headers).await(TIMEOUT);
  }

  protected <Request, Response> void assertFails(ServiceMethod<Response, Request> method, Request request,
      Map<String, String> headers, GrpcStatus status, String... parts) {
    assertFailure(catchThrowable(() -> call(method, request, headers)), status, parts);
  }

  protected void assertFailure(Throwable failure, GrpcStatus status, String... parts) {
    assertThat(failure).isInstanceOfSatisfying(StatusException.class, exception -> {
      assertThat(exception.status()).as(exception.message()).isEqualTo(status);
      assertThat(parts).allSatisfy(part -> assertThat(exception.message()).contains(part));
    });
  }

  protected Map<String, String> connect(String service) throws TimeoutException {
    return Map.of("authorization", "Bearer " + call(RecordServiceGrpcClient.Connect, ConnectRequest.newBuilder()
        .setService(service).build(), Map.of()).getToken());
  }

  protected Map<String, String> asService() throws TimeoutException {
    return connect("alarm");
  }

  protected void create(Message... records) throws TimeoutException {
    call(RecordServiceGrpcClient.WriteRecords, createWriteRequest(records), asService());
  }

  protected WriteRecordsRequest createWriteRequest(Message... records) {
    return WriteRecordsRequest.newBuilder().addAllWrites(Arrays.stream(records).map(record -> Write.newBuilder()
        .setCreate(CreateRecord.newBuilder().setRecord(Any.pack(record))).build()).toList()).build();
  }

  protected Project createProject(String id) {
    return Project.newBuilder().setId(id).setDisplayName(id).setState(Project.State.ACTIVE).build();
  }

  protected <M extends Message> M read(Any record, Class<M> type) {
    try {
      return record.unpack(type);
    } catch (InvalidProtocolBufferException failure) {
      throw new AssertionError(failure);
    }
  }
}
