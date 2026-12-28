package dev.cloudeko.backend.tests.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.google.protobuf.ByteString;
import com.google.protobuf.DescriptorProtos.EnumDescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Label;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.DynamicMessage;
import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.Collection;
import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.examples.v1.Secret;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.storage.internal.CollectionVersionBackend;
import dev.cloudeko.backend.storage.v1.EventEntity;
import dev.cloudeko.backend.tests.example.ExampleDescriptors;
import dev.cloudeko.backend.tests.example.PeopleDescriptors;
import dev.cloudeko.backend.tests.example.PlantDescriptors;
import dev.cloudeko.backend.tests.record.RecordDatabaseTest;
import dev.cloudeko.backend.tests.record.TestBackend;
import dev.cloudeko.data.Database;
import dev.cloudeko.data.Table;
import dev.cloudeko.data.protobuf.ProtobufExtension;
import dev.cloudeko.schema.protobuf.IndexOptions;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

public abstract class CollectionServiceDatabaseTest extends RecordDatabaseTest {

  private static final String PROJECT = "example.plant.v1.Project";
  private static final String SECRET = "example.plant.v1.Secret";
  private static final String LOG = "example.log.v1.AlarmTransition";

  @Override
  protected void saveInitialCollections() {
  }

  private int getVersion(String service) throws TimeoutException {
    return new CollectionVersionBackend(database).findLast(service).await(TIMEOUT).orElseThrow().getVersion();
  }

  private Database createDatabase() {
    return Database.builder(pool, sqlDatabase.createDriver()).extension(new ProtobufExtension()).build();
  }

  private Throwable failSave(String service, ExampleDescriptors descriptors) {
    return catchThrowable(() -> save(service, descriptors));
  }

  private Table<Message> createTable(String collection) {
    Message prototype = catalog.getCollection(collection).entityPrototype();
    return createDatabase().table(new ProtobufExtension().model(prototype).orElseThrow());
  }

  private Message createProject(String id, String displayName) {
    Descriptor descriptor = catalog.getCollection(PROJECT).getDescriptor();
    return DynamicMessage.newBuilder(descriptor).setField(descriptor.findFieldByName("id"), id).setField(descriptor
        .findFieldByName("etag"), "1").setField(descriptor.findFieldByName("display_name"), displayName).setField(
            descriptor.findFieldByName("state"), descriptor.findEnumTypeByName("State").findValueByName("ACTIVE"))
        .build();
  }

  private String getText(Message message, String field) {
    return message.getField(message.getDescriptorForType().findFieldByName(field)).toString();
  }

  private ExampleDescriptors withUniqueDisplayName() {
    return new PlantDescriptors().changeTable("Project", table -> table.addIndex(IndexOptions.newBuilder().addFields(
        "display_name").setUnique(true)));
  }

  @Test
  void createsTheTablesOfTheCollections() throws TimeoutException {
    save("alarm", new PlantDescriptors());

    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);

    assertThat(getVersion("alarm")).isEqualTo(1);
    assertThat(createTable(PROJECT).find("ledger").await(TIMEOUT)).hasValueSatisfying(project -> assertThat(getText(project,
        "display_name")).isEqualTo("Ledger"));
  }

  @Test
  void keepsIdsThatDifferByCaseApart() throws TimeoutException {
    save("alarm", new PlantDescriptors());

    createTable(PROJECT).insert(List.of(createProject("ledger", "a"), createProject("LEDGER", "b"))).await(TIMEOUT);

    assertThat(createTable(PROJECT).find("Ledger").await(TIMEOUT)).isEmpty();
    assertThat(getText(createTable(PROJECT).find("LEDGER").await(TIMEOUT).orElseThrow(), "display_name")).isEqualTo("b");
  }

  @Test
  void doesNothingWhenTheSaveIsTheSame() throws TimeoutException {
    save("alarm", new PlantDescriptors());

    save("alarm", new PlantDescriptors());

    assertThat(getVersion("alarm")).isEqualTo(1);
    assertThat(new CollectionVersionBackend(database).count().await(TIMEOUT)).isEqualTo(1);
  }

  @Test
  void addsAFieldAndKeepsTheRecords() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);

    save("alarm", new PlantDescriptors().changeMessage("Project", message -> message.addField(
        FieldDescriptorProto.newBuilder().setName("site").setNumber(9).setType(Type.TYPE_STRING).setLabel(
            Label.LABEL_OPTIONAL))));

    assertThat(getVersion("alarm")).isEqualTo(2);
    assertThat(createTable(PROJECT).find("ledger").await(TIMEOUT)).hasValueSatisfying(project -> {
      assertThat(getText(project, "display_name")).isEqualTo("Ledger");
      assertThat(getText(project, "site")).isEmpty();
    });
  }

  @Test
  void keepsTheValuesOfAFieldWithANewName() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);

    save("alarm", new PlantDescriptors().changeField("Project", "display_name", field -> field.setName("title").setJsonName(
        "title")));

    assertThat(createTable(PROJECT).find("ledger").await(TIMEOUT)).hasValueSatisfying(project -> assertThat(getText(project,
        "title")).isEqualTo("Ledger"));
  }

  @Test
  void deletesAFieldWithItsValues() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);

    save("alarm", new PlantDescriptors().withoutField("Project", "display_name"));

    assertThat(catalog.getCollection(PROJECT).getDescriptor().findFieldByName("display_name")).isNull();
    assertThat(createTable(PROJECT).find("ledger").await(TIMEOUT)).hasValueSatisfying(project -> assertThat(getText(project,
        "state")).isEqualTo("ACTIVE"));
    save("alarm", new PlantDescriptors());
    assertThat(getText(createTable(PROJECT).find("ledger").await(TIMEOUT).orElseThrow(), "display_name")).isEmpty();
  }

  @Test
  void deletesAFieldTogetherWithItsUniqueIndex() throws TimeoutException {
    save("alarm", withUniqueDisplayName());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);

    save("alarm", new PlantDescriptors().withoutField("Project", "display_name"));

    assertThat(createTable(PROJECT).find("ledger").await(TIMEOUT)).isPresent();
  }

  private ExampleDescriptors withShortDisplayName(int length) {
    return new PlantDescriptors().changeColumn("Project", "display_name", column -> column.getTextBuilder().setLength(length));
  }

  @Test
  void shortensAFieldOnlyWhenEveryValueFits() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);

    Throwable failure = failSave("alarm", withShortDisplayName(5));
    save("alarm", withShortDisplayName(6));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'" + PROJECT + "'", "'display_name'", "'text(5)'");
    assertThat(getVersion("alarm")).isEqualTo(2);
    assertThat(getText(createTable(PROJECT).find("ledger").await(TIMEOUT).orElseThrow(), "display_name")).isEqualTo("Ledger");
  }

  @Test
  void neverCutsTheValuesOfAFieldThatAlsoGetsANewName() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);

    Throwable failure = failSave("alarm", withShortDisplayName(5).changeField("Project", "display_name", field -> field.setName(
        "title").setJsonName("title")));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'title'", "'text(5)'");
    assertThat(getText(createTable(PROJECT).find("ledger").await(TIMEOUT).orElseThrow(), "display_name")).isEqualTo("Ledger");
  }

  private ExampleDescriptors withoutTheStateArchived() {
    return new PlantDescriptors().changeMessage("Project", message -> {
      EnumDescriptorProto.Builder state = message.getEnumTypeBuilderList().stream().filter(type -> type.getName().equals(
          "State")).findFirst().orElseThrow();
      state.removeValue(IntStream.range(0, state.getValueCount()).filter(i -> state.getValue(i).getName().equals(
          "ARCHIVED")).findFirst().orElseThrow());
    });
  }

  @Test
  void removesAnEnumValueOnlyWhenNoRecordHasIt() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    Message ledger = createProject("ledger", "Ledger");
    FieldDescriptor state = ledger.getDescriptorForType().findFieldByName("state");
    createTable(PROJECT).insert(ledger.toBuilder().setField(state, state.getEnumType().findValueByName("ARCHIVED")).build())
        .await(TIMEOUT);

    Throwable failure = failSave("alarm", withoutTheStateArchived());
    Table<Message> projects = createTable(PROJECT);
    projects.execute(projects.delete().where("id = \"ledger\"")).await(TIMEOUT);
    createTable(PROJECT).insert(createProject("archive", "Archive")).await(TIMEOUT);
    save("alarm", withoutTheStateArchived());

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'" + PROJECT + "'", "'state'");
    assertThat(getText(createTable(PROJECT).find("archive").await(TIMEOUT).orElseThrow(), "state")).isEqualTo("ACTIVE");
  }

  @Test
  void keepsTheCollectionsThatASaveDoesNotName() throws TimeoutException {
    save("alarm", new PlantDescriptors());

    backend.collections.save("alarm", List.of(new PlantDescriptors().toCollections().getFirst())).await(TIMEOUT);

    assertThat(catalog.getCollections()).hasSize(4);
    assertThat(getVersion("alarm")).isEqualTo(1);
  }

  @Test
  void refusesACollectionThatIsGivenTwice() {
    List<Collection> duplicateCollections = Stream
        .concat(new PlantDescriptors().toCollections().stream(), new PlantDescriptors()
            .toCollections().stream())
        .toList();

    assertFailure(catchThrowable(() -> backend.collections.save("alarm", duplicateCollections).await(TIMEOUT)),
        GrpcStatus.INVALID_ARGUMENT, "twice");
  }

  @Test
  void deletesACollectionWithItsRecords() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createProject("ledger");
    write(ALARM_SERVICE, create(Secret.newBuilder().setId("s1").setProjectId("ledger").setCiphertext(ByteString
        .copyFromUtf8("x")).build()));

    deleteCollection("alarm", SECRET);
    save("alarm", new PlantDescriptors());

    assertThat(listSecrets()).isEmpty();
    assertThat(listProjects(ALARM_SERVICE)).containsExactly("ledger");
  }

  @Test
  void refusesToDeleteACollectionThatAnotherOneRefersTo() throws TimeoutException {
    save("alarm", new PlantDescriptors());

    Throwable failure = catchThrowable(() -> deleteCollection("alarm", PROJECT));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'" + PROJECT + "'");
    assertThat(catalog.getCollections()).hasSize(4);
  }

  @Test
  void deletesNoCollectionOfAnotherService() throws TimeoutException {
    save("alarm", new PlantDescriptors());

    assertFailure(catchThrowable(() -> deleteCollection("history", SECRET)), GrpcStatus.NOT_FOUND, "'" + SECRET + "'");
  }

  @Test
  void keepsTheCollectionsOfTwoServicesApart() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    save("alarm-log", new PlantDescriptors().movePackage("example.log.v1"));

    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);

    Table<Message> logProjects = createTable("example.log.v1.Project");
    assertThat(logProjects.count(logProjects.query()).await(TIMEOUT)).isZero();
  }

  @Test
  void refusesACollectionOfAnotherService() throws TimeoutException {
    save("alarm", new PlantDescriptors());

    Throwable failure = failSave("alarm-log", new PlantDescriptors());

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "belongs to the service 'alarm'");
  }

  @Test
  void refusesARuleOnACollectionThatNoServiceHas() {
    Throwable failure = failSave("alarm", new PlantDescriptors().collection("Alarm", collection -> collection
        .addRule(Rule.newBuilder().addActions(Rule.Action.VIEW).setPermission("alarms.get").setField("project_id")
            .setCollection("example.site.v1.Site"))));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'example.site.v1.Site'");
  }

  @Test
  void refusesACollectionThatIsUnderItself() {
    Throwable failure = failSave("alarm", new PlantDescriptors().collection("Project", collection -> collection
        .getParentBuilder().setCollection(PROJECT).setField("display_name")));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'" + PROJECT + "'", "under itself");
  }

  @Test
  void asksForPermissionsOnACollectionOfAnotherService() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createProject("ledger");
    createRole("operator", "alarms.get", "projects.get");
    io.vertx.ext.auth.User anne = createAccount("anne");
    createBinding("operator", "anne", "ledger");

    save("alarm-log", createLogDescriptors());
    write(ALARM_SERVICE, create(DynamicMessage.newBuilder(catalog.getCollection(LOG).getDescriptor()).setField(catalog
        .getCollection(LOG).getDescriptor().findFieldByName("project_id"), "ledger").build()));

    assertThat(records.count(anne, Query.newBuilder().setCollection(LOG).build()).await(TIMEOUT)).isEqualTo(1);
    assertThat(records.count(createSubject("bob"), Query.newBuilder().setCollection(LOG).build()).await(TIMEOUT)).isZero();
  }

  @Test
  void refusesToDeleteACollectionThatAnotherServiceNeeds() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    save("alarm-log", createLogDescriptors());
    deleteCollection("alarm", "example.plant.v1.Alarm");
    deleteCollection("alarm", "example.plant.v1.AlarmTransition");
    deleteCollection("alarm", SECRET);

    Throwable failure = catchThrowable(() -> deleteCollection("alarm", PROJECT));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'" + LOG + "'", "'" + PROJECT + "'");
  }

  @Test
  void savesTheCollectionOnceItsRecordsFit() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createTable(PROJECT).insert(List.of(createProject("ledger", "Same"), createProject("archive", "Same"))).await(TIMEOUT);

    Throwable failure = failSave("alarm", withUniqueDisplayName());
    Table<Message> projects = createTable(PROJECT);
    projects.execute(projects.delete().where("id = \"archive\"")).await(TIMEOUT);
    save("alarm", withUniqueDisplayName());

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'display_name'", "the same");
    assertThat(getVersion("alarm")).isEqualTo(2);
    assertThat(catchThrowable(() -> createTable(PROJECT).insert(createProject("copy", "Same")).await(TIMEOUT))).isNotNull();
  }

  private ExampleDescriptors withSite() {
    return new PlantDescriptors().changeMessage("Project",
        message -> message.addField(FieldDescriptorProto.newBuilder().setName(
            "site").setNumber(9).setType(Type.TYPE_STRING).setLabel(Label.LABEL_OPTIONAL)));
  }

  private void assertContinues() throws TimeoutException {
    pool.query("UPDATE backend_collection_version SET statement_count = 0 WHERE version = 2").execute().await(TIMEOUT);
    TestBackend restartedBackend = createBackend();
    restartedBackend.start().await(TIMEOUT);

    assertThat(restartedBackend.catalog.getCollection(PROJECT).getDescriptor().findFieldByName("site")).isNull();
    restartedBackend.collections.save("alarm", withSite().toCollections()).await(TIMEOUT);
    backend.collections.start().await(TIMEOUT);

    assertThat(getVersion("alarm")).isEqualTo(2);
    assertThat(restartedBackend.catalog.getCollection(PROJECT).getDescriptor().findFieldByName("site")).isNotNull();
    assertThat(getText(createTable(PROJECT).find("ledger").await(TIMEOUT).orElseThrow(), "site")).isEmpty();
  }

  @Test
  void continuesASaveThatStoppedBeforeItsFirstStatement() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);
    save("alarm", withSite());
    backend.collections.save("alarm", new PlantDescriptors().toCollections()).await(TIMEOUT);
    pool.query("DELETE FROM backend_collection_version WHERE version = 3").execute().await(TIMEOUT);

    assertContinues();
  }

  @Test
  void continuesASaveThatStoppedBeforeItCountedItsStatement() throws TimeoutException {
    assumeFalse(sqlDatabase.hasTransactionalTables());
    save("alarm", new PlantDescriptors());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);
    save("alarm", withSite());

    assertContinues();
  }

  @Test
  void readsTheCollectionsOfAnEarlierStart() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    save("alarm-log", new PlantDescriptors().movePackage("example.log.v1"));
    TestBackend restartedBackend = createBackend();

    restartedBackend.start().await(TIMEOUT);

    assertThat(restartedBackend.catalog.getCollections()).hasSize(8);
    assertThat(restartedBackend.catalog.getPermissions()).isEqualTo(catalog.getPermissions());
  }

  @Test
  void runsTheSavesOfOneServiceOneAfterTheOther() throws TimeoutException {
    Future.join(backend.collections.save("alarm", new PlantDescriptors().toCollections()), backend.collections
        .save("alarm", withUniqueDisplayName().toCollections())).await(TIMEOUT);

    assertThat(getVersion("alarm")).isEqualTo(2);
  }

  @Test
  void forgetsTheEventsOfATriggerThatIsGone() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    Table<EventEntity> events = database.table(EventEntity.getDefaultInstance());
    events.insert(EventEntity.newBuilder().setId("1").setService("alarm").setCollection("example.plant.v1.Alarm")
        .setTriggerName("publish").setRecordId("a1").build()).await(TIMEOUT);

    save("alarm", new PlantDescriptors().collection("Alarm", collection -> collection.clearTriggers()));

    assertThat(events.count(events.query()).await(TIMEOUT)).isZero();
  }

  private ExampleDescriptors createPrivateDescriptors() {
    return new PlantDescriptors().withoutMessage("Alarm").withoutMessage("AlarmTransition").withoutMessage("Secret")
        .collection("Project", collection -> collection.clearRule().addRule(Rule.newBuilder().addActions(
            Rule.Action.LIST).addActions(Rule.Action.VIEW).addActions(Rule.Action.UPDATE).addActions(Rule.Action.CREATE)
            .setFilter("id = {subject}")));
  }

  private ExampleDescriptors createLogDescriptors() {
    Rule rule = Rule.newBuilder().addActions(Rule.Action.LIST).addActions(Rule.Action.VIEW).addActions(
        Rule.Action.CREATE).setPermission("alarms.get").setField("project_id").setCollection(PROJECT).build();
    return new PlantDescriptors().withoutMessage("Alarm").withoutMessage("Secret").withoutMessage("Project").changeField(
        "AlarmTransition", "state", field -> field.clearTypeName().setType(Type.TYPE_STRING)).movePackage(
            "example.log.v1")
        .collection("AlarmTransition", collection -> collection.clearRule().addRule(rule));
  }

  @Test
  void forgetsTheBindingsOnceNoRuleAsksForPermissionsOnTheCollection() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createProject("ledger");
    createRole("viewer", "projects.get");
    io.vertx.ext.auth.User anne = createAccount("anne");
    createBinding("viewer", "anne", "ledger");

    deleteCollection("alarm", SECRET);
    deleteCollection("alarm", "example.plant.v1.AlarmTransition");
    deleteCollection("alarm", "example.plant.v1.Alarm");
    save("alarm", createPrivateDescriptors());
    save("alarm", new PlantDescriptors());

    assertThat(listBindings("anne")).isEmpty();
    assertThat(listProjects(ALARM_SERVICE)).containsExactly("ledger");
    assertThat(listProjects(anne)).isEmpty();
  }

  @Test
  void grantsRolesOnRecordsThatExistedBeforeTheRule() throws TimeoutException {
    save("alarm", createPrivateDescriptors());
    createTable(PROJECT).insert(createProject("ledger", "Ledger")).await(TIMEOUT);
    save("alarm", new PlantDescriptors());
    createRole("viewer", "projects.get");
    io.vertx.ext.auth.User anne = createAccount("anne");

    createBinding("viewer", "anne", "ledger");

    assertThat(listProjects(anne)).containsExactly("ledger");
  }

  private ExampleDescriptors createServiceOnlyDescriptors() {
    return new PlantDescriptors().collection("Alarm", collection -> collection.removeRule(0))
        .collection("AlarmTransition", collection -> collection.removeRule(0));
  }

  @Test
  void keepsTheRolesWhenACollectionLosesAPermission() throws TimeoutException {
    save("alarm", new PlantDescriptors());
    createProject("ledger");
    createRole("operator", "alarms.get", "projects.get");
    io.vertx.ext.auth.User anne = createAccount("anne");
    createBinding("operator", "anne", "ledger");

    save("alarm", createServiceOnlyDescriptors());

    assertThat(backend.roles.get(ALARM_SERVICE, "operator").await(TIMEOUT).getPermissionsList()).containsExactly(
        "alarms.get", "projects.get");
    assertThat(listProjects(anne)).containsExactly("ledger");
    createRole("operator", "alarms.get");
    assertFailure(catchThrowable(() -> createRole("viewer", "alarms.get")), GrpcStatus.INVALID_ARGUMENT, "'alarms.get'");
  }

  @Test
  void refusesAnotherParentForACollection() throws TimeoutException {
    save("alarm", new PlantDescriptors());

    Throwable failure = failSave("alarm", new PlantDescriptors().collection("Secret", collection -> collection
        .getParentBuilder().setCollection(PROJECT).setField("project_id")));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'" + SECRET + "'", "'parent'");
  }

  @Test
  void refusesACollectionOfTheServiceItself() {
    Throwable failure = failSave("alarm", new PlantDescriptors().movePackage("cloudeko.backend.v1").changeMessage("Project",
        message -> message.setName("ClientApplication"))
        .changeField("ClientApplication", "state", field -> field.setTypeName(".cloudeko.backend.v1.ClientApplication.State"))
        .withoutMessage("Alarm")
        .withoutMessage("AlarmTransition").withoutMessage(
            "Secret"));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "belongs to the service 'cloudeko-backend'");
  }

  @Test
  void keepsOneCollectionOfAccounts() throws TimeoutException {
    save("people", new PeopleDescriptors());

    Throwable failure = failSave("visitors", new PeopleDescriptors().movePackage("example.visitors.v1"));

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'example.people.v1.User'");
    assertThat(catalog.getAccountCollection().getName()).isEqualTo("example.people.v1.User");
  }

  @Test
  void deletesTheCollectionOfAccountsOnlyWhenItIsEmpty() throws TimeoutException {
    save("people", new PeopleDescriptors());
    write(ALARM_SERVICE, create(User.newBuilder().setId("anne").setUsername("anne").build()));

    Throwable failure = catchThrowable(() -> deleteCollection("people", "example.people.v1.User"));
    write(ALARM_SERVICE, delete(User.getDefaultInstance(), "anne", ""));
    deleteCollection("people", "example.people.v1.User");

    assertFailure(failure, GrpcStatus.FAILED_PRECONDITION, "'example.people.v1.User'", "accounts");
    assertThat(catalog.findAccountCollection()).isEmpty();
  }

  @Test
  void addsAFieldToTheAccounts() throws TimeoutException {
    save("people", new PeopleDescriptors().withoutField("User", "phone"));
    write(ALARM_SERVICE, create(User.newBuilder().setId("anne").setUsername("anne").build()));

    save("people", new PeopleDescriptors());
    write(ALARM_SERVICE, create(User.newBuilder().setId("bob").setUsername("bob").setPhone("112").build()));

    assertThat(list(ALARM_SERVICE, User.getDefaultInstance(), "")).extracting(User::getPhone).containsExactly("", "112");
  }
}
