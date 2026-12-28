package dev.cloudeko.backend.tests.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.protobuf.Any;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.CreateRecord;
import dev.cloudeko.backend.api.v1.DeleteRecord;
import dev.cloudeko.backend.api.v1.DeleteRecords;
import dev.cloudeko.backend.api.v1.FieldTransform;
import dev.cloudeko.backend.api.v1.ListRecordsRequest;
import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.Role;
import dev.cloudeko.backend.api.v1.UpdateRecord;
import dev.cloudeko.backend.api.v1.UpdateRecords;
import dev.cloudeko.backend.api.v1.UpsertRecord;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.connection.internal.ServiceName;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.AlarmTransition;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.Secret;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.record.internal.RecordService;
import dev.cloudeko.backend.tests.access.IamDatabaseTest;
import dev.cloudeko.backend.tests.example.ExampleDescriptors;
import dev.cloudeko.backend.tests.example.PeopleDescriptors;
import dev.cloudeko.backend.tests.example.PlantDescriptors;
import dev.cloudeko.data.Database;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.json.JsonObject;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.threeten.extra.MutableClock;

public abstract class RecordDatabaseTest extends IamDatabaseTest {

  protected static final io.vertx.ext.auth.User ALARM_SERVICE = new ServiceName("alarm").toUser();
  protected static final Alarm NEW_ALARM = Alarm.newBuilder().setId("a1").setProjectId("ledger").setSignal("boiler/temp")
      .build();

  protected final MutableClock clock = MutableClock.of(Instant.now().truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);

  protected TestBackend backend;
  private Context context;
  protected Database database;
  protected CollectionCatalog catalog;
  protected RecordService records;
  protected SessionService sessions;

  @BeforeEach
  void startBackend() throws TimeoutException {
    context = vertx.getOrCreateContext();
    backend = createBackend();
    database = backend.database;
    catalog = backend.catalog;
    records = backend.records;
    sessions = backend.sessions;
    backend.start().await(TIMEOUT);
    saveInitialCollections();
  }

  protected TestBackend createBackend() {
    return new TestBackend(vertx, pool, sqlDatabase, iam, clock, Duration.ofMinutes(1));
  }

  protected void saveInitialCollections() throws TimeoutException {
    save("alarm", new PlantDescriptors());
  }

  protected void save(String service, ExampleDescriptors descriptors) throws TimeoutException {
    backend.collections.save(service, descriptors.toCollections()).await(TIMEOUT);
  }

  protected void deleteCollection(String service, String name) throws TimeoutException {
    backend.collections.delete(service, name).await(TIMEOUT);
  }

  protected <T> T onContext(Supplier<T> work) throws TimeoutException {
    Promise<T> result = Promise.promise();
    context.runOnContext(_ -> Future.succeededFuture().map(_ -> work.get()).onComplete(result));
    return result.future().await(TIMEOUT);
  }

  protected Any toAny(Message record) {
    return Any.newBuilder().setTypeUrl("type.googleapis.com/" + record.getDescriptorForType().getFullName()).setValue(
        record.toByteString()).build();
  }

  protected Write create(Message record, FieldTransform... transforms) {
    return Write.newBuilder().setCreate(CreateRecord.newBuilder().setRecord(toAny(record)).addAllTransforms(Arrays.asList(
        transforms))).build();
  }

  protected Write create(User account, String password) {
    return Write.newBuilder().setCreate(CreateRecord.newBuilder().setRecord(toAny(account)).setPassword(password)).build();
  }

  protected Write createIfAbsent(Message record) {
    return Write.newBuilder().setCreate(CreateRecord.newBuilder().setRecord(toAny(record)).setIfAbsent(true)).build();
  }

  protected Write createIfAbsent(User account, String password) {
    return Write.newBuilder().setCreate(CreateRecord.newBuilder().setRecord(toAny(account)).setPassword(password)
        .setIfAbsent(true)).build();
  }

  protected Write update(Message record, String... fields) {
    UpdateRecord.Builder update = UpdateRecord.newBuilder().setRecord(toAny(record));
    update.getFieldsBuilder().addAllPaths(Arrays.asList(fields));
    return Write.newBuilder().setUpdate(update).build();
  }

  protected Write transform(Message record, FieldTransform... transforms) {
    return Write.newBuilder().setUpdate(UpdateRecord.newBuilder().setRecord(toAny(record)).addAllTransforms(Arrays.asList(
        transforms))).build();
  }

  protected Write upsert(Message record, String... fields) {
    return Write.newBuilder().setUpsert(UpsertRecord.newBuilder().setRecord(toAny(record)).addAllUniqueFields(Arrays.asList(
        fields))).build();
  }

  protected Write delete(Message record, String id, String etag) {
    return Write.newBuilder().setDelete(DeleteRecord.newBuilder().setCollection(getTypeName(record)).setId(id).setEtag(etag))
        .build();
  }

  protected Write deleteMatching(Message prototype, String filter) {
    return Write.newBuilder().setDeleteRecords(DeleteRecords.newBuilder().setQuery(createQuery(prototype, filter))
        .setReturnRecords(true)).build();
  }

  protected Write updateMatching(Message values, String filter, String... fields) {
    UpdateRecords.Builder update = UpdateRecords.newBuilder().setQuery(createQuery(values, filter)).setValues(toAny(values));
    update.getFieldsBuilder().addAllPaths(Arrays.asList(fields));
    return Write.newBuilder().setUpdateRecords(update).build();
  }

  protected Write require(Message prototype, String filter) {
    return Write.newBuilder().setRequire(createQuery(prototype, filter)).build();
  }

  protected Query createQuery(Message prototype, String filter) {
    return Query.newBuilder().setCollection(getTypeName(prototype)).setFilter(filter).build();
  }

  protected String getTypeName(Message record) {
    return record.getDescriptorForType().getFullName();
  }

  protected List<WriteResponse> write(io.vertx.ext.auth.User user, Write... batch) throws TimeoutException {
    return records.write(user, List.of(batch)).await(TIMEOUT);
  }

  protected Throwable failWrite(io.vertx.ext.auth.User user, Write... batch) {
    return catchThrowable(() -> write(user, batch));
  }

  protected io.vertx.ext.auth.User createSubject(String account) {
    return io.vertx.ext.auth.User.create(new JsonObject().put("sub", account).put("sid", "session").put("txn", "transaction")
        .put("auth_time", clock.instant().getEpochSecond()));
  }

  protected void savePeopleCollections() throws TimeoutException {
    save("people", new PeopleDescriptors());
  }

  protected io.vertx.ext.auth.User createAccount(String id) throws TimeoutException {
    if (catalog.findAccountCollection().isEmpty()) {
      savePeopleCollections();
    }
    write(ALARM_SERVICE, create(User.newBuilder().setId(id).setUsername(id).build()));
    return createSubject(id);
  }

  protected void createRole(String id, String... permissions) throws TimeoutException {
    setRole(ALARM_SERVICE, id, permissions);
  }

  protected void setRole(io.vertx.ext.auth.User user, String id, String... permissions) throws TimeoutException {
    backend.roles.set(user, Role.newBuilder().setId(id).addAllPermissions(List.of(permissions)).build()).await(TIMEOUT);
  }

  protected void createBinding(String role, String account, String project) throws TimeoutException {
    createBinding(ALARM_SERVICE, binding(role, account, project));
  }

  protected void createBinding(io.vertx.ext.auth.User user, Binding binding) throws TimeoutException {
    backend.bindings.create(user, binding).await(TIMEOUT);
  }

  protected void deleteBinding(String role, String account, String project) throws TimeoutException {
    backend.bindings.delete(ALARM_SERVICE, binding(role, account, project)).await(TIMEOUT);
  }

  protected List<Binding> listBindings(String account) throws TimeoutException {
    return backend.bindings.listByAccount(ALARM_SERVICE, account).await(TIMEOUT);
  }

  protected Binding binding(String role, String account, String project) {
    return Binding.newBuilder().setRole(role).setAccount(account)
        .setResourceType(project.isEmpty() ? "" : getTypeName(Project.getDefaultInstance())).setResourceId(project).build();
  }

  protected Project createProject(String id) throws TimeoutException {
    return writeProject(create(Project.newBuilder().setId(id).setDisplayName(id).setState(Project.State.ACTIVE).build()));
  }

  protected Project writeProject(Write write) throws TimeoutException {
    return read(write(ALARM_SERVICE, write).getFirst().getRecords(0), Project.getDefaultInstance());
  }

  protected Alarm writeAlarm(io.vertx.ext.auth.User user, Write write) throws TimeoutException {
    return read(write(user, write).getFirst().getRecords(0), Alarm.getDefaultInstance());
  }

  protected Alarm getAlarm(String id) throws TimeoutException {
    return read(records.get(ALARM_SERVICE, getTypeName(Alarm.getDefaultInstance()), id).await(TIMEOUT), Alarm
        .getDefaultInstance());
  }

  protected <M extends Message> List<M> list(io.vertx.ext.auth.User user, M prototype, String filter) throws TimeoutException {
    return records.list(user, ListRecordsRequest.newBuilder().setQuery(createQuery(prototype, filter)).setOrderBy("id")
        .setPageSize(1000).build()).await(TIMEOUT).getRecordsList().stream().map(record -> read(record, prototype)).toList();
  }

  protected List<String> listProjects(io.vertx.ext.auth.User user) throws TimeoutException {
    return list(user, Project.getDefaultInstance(), "").stream().map(Project::getId).toList();
  }

  protected List<String> listAlarms(io.vertx.ext.auth.User user, String filter) throws TimeoutException {
    return list(user, Alarm.getDefaultInstance(), filter).stream().map(Alarm::getId).toList();
  }

  protected List<String> listTransitions() throws TimeoutException {
    return list(ALARM_SERVICE, AlarmTransition.getDefaultInstance(), "").stream().map(AlarmTransition::getId).toList();
  }

  protected List<String> listSecrets() throws TimeoutException {
    return list(ALARM_SERVICE, Secret.getDefaultInstance(), "").stream().map(Secret::getId).toList();
  }

  protected <M extends Message> M read(Any record, M prototype) {
    try {
      return record.unpackSameTypeAs(prototype);
    } catch (InvalidProtocolBufferException failure) {
      throw new AssertionError(failure);
    }
  }

  protected void assertFailure(Throwable failure, GrpcStatus status, String... parts) {
    assertThat(failure).asInstanceOf(InstanceOfAssertFactories.type(StatusException.class)).satisfies(statusFailure -> {
      assertThat(statusFailure.status()).describedAs(statusFailure.message()).isEqualTo(status);
      assertThat(List.of(parts)).allSatisfy(part -> assertThat(statusFailure.message()).contains(part));
    });
  }
}
