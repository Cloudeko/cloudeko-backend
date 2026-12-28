package dev.cloudeko.backend.tests.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.params.provider.Arguments.argumentSet;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Label;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.api.v1.OptionsProto;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.impl.CatalogCompilation;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.Reference;
import dev.cloudeko.backend.collection.internal.ServiceCatalog;
import dev.cloudeko.backend.collection.internal.ServiceSource;
import dev.cloudeko.backend.database.impl.MariaDatabase;
import dev.cloudeko.backend.database.impl.PostgresDatabase;
import dev.cloudeko.backend.database.impl.SqlServerDatabase;
import dev.cloudeko.backend.database.impl.SqliteDatabase;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.tests.example.ExampleDescriptors;
import dev.cloudeko.backend.tests.example.PeopleDescriptors;
import dev.cloudeko.backend.tests.example.PlantDescriptors;
import dev.cloudeko.schema.TableName;
import dev.cloudeko.schema.attribute.ForeignKey;
import dev.cloudeko.schema.protobuf.Action;
import dev.cloudeko.schema.protobuf.ActionOptions;
import dev.cloudeko.schema.protobuf.DeleteAction;
import dev.cloudeko.schema.protobuf.Event;
import dev.cloudeko.schema.protobuf.TableForeignKeyOptions;
import dev.cloudeko.schema.protobuf.TriggerOptions;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class CatalogCompilationTest {

  private static final SqlDatabase POSTGRES = new PostgresDatabase(createOptions("postgresql"));

  private static DatabaseOptions createOptions(String scheme) {
    return new DatabaseOptions().setUrl(scheme + "://db/backend").setUser("anne");
  }

  static List<Arguments> putsTheTablesInTheSchemaOfTheService() {
    return List.of(Arguments.of(POSTGRES, "alarm_log"),
        Arguments.of(new SqlServerDatabase(createOptions("sqlserver")), "alarm_log"),
        Arguments.of(new MariaDatabase(createOptions("mariadb")), "backend_alarm_log"));
  }

  private static Rule.Builder createViewRule() {
    return Rule.newBuilder().addActions(Rule.Action.VIEW);
  }

  private ServiceCatalog compile(SqlDatabase database, String service,
      List<dev.cloudeko.backend.api.v1.Collection> collections) {
    return new CatalogCompilation(database, service, new ServiceSource(List.of()).withCollections(collections)).toCatalog();
  }

  private Throwable fail(List<dev.cloudeko.backend.api.v1.Collection> collections) {
    return catchThrowable(() -> compile(POSTGRES, "alarm", collections));
  }

  private void assertInvalid(Throwable failure, String... parts) {
    assertThat(failure).isInstanceOfSatisfying(StatusException.class, status -> {
      assertThat(status.status()).isEqualTo(GrpcStatus.INVALID_ARGUMENT);
      assertThat(status.message()).contains(parts).endsWith(".");
    });
  }

  @Test
  void readsTheCollectionsWithTheirPermissions() {
    ServiceCatalog catalog = compile(POSTGRES, "alarm", new PlantDescriptors().toCollections());

    assertThat(catalog.collectionsByName()).containsOnlyKeys("example.plant.v1.Project", "example.plant.v1.Alarm",
        "example.plant.v1.AlarmTransition", "example.plant.v1.Secret");
    assertThat(catalog.getPermissions()).containsExactlyInAnyOrder("projects.get", "projects.create",
        "projects.update", "alarms.get", "alarms.update", "alarms.export", "secrets.get", "secrets.create",
        "secrets.delete");
  }

  @Test
  void keepsTheActionOfAReferenceForTheService() {
    ServiceCatalog catalog = compile(POSTGRES, "alarm", new PlantDescriptors().toCollections());

    Collection alarm = catalog.collectionsByName().get("example.plant.v1.Alarm");
    assertThat(alarm.references()).singleElement().satisfies(reference -> {
      assertThat(reference.target()).isEqualTo("example.plant.v1.Project");
      assertThat(reference.fields()).containsExactly("project_id");
      assertThat(reference.targetFields()).containsExactly("id");
      assertThat(reference.deletion()).isEqualTo(Reference.Deletion.CASCADE);
    });
    ForeignKey key = catalog.tables().table(new TableName("alarm", "alarm")).orElseThrow().attributes(
        ForeignKey.class).getFirst();
    assertThat(key).hasToString(key.toString()).extracting(ForeignKey::onDelete).hasToString("NO_ACTION");
  }

  @ParameterizedTest
  @MethodSource
  void putsTheTablesInTheSchemaOfTheService(SqlDatabase database, String schema) {
    ServiceCatalog catalog = compile(database, "alarm-log", new PlantDescriptors().toCollections());

    assertThat(catalog.tables().names()).contains(new TableName(schema, "alarm_transition"));
  }

  @Test
  void putsTheServiceInTheNamesOfTheTablesOnSqlite() {
    List<dev.cloudeko.backend.api.v1.Collection> collections = new PlantDescriptors()
        .changeTable("Alarm", table -> table.setName("signals").getIndexBuilder(0)
            .setName("by_signal"))
        .toCollections();

    ServiceCatalog catalog = compile(new SqliteDatabase(new DatabaseOptions().setUrl("sqlite:backend.db"), Path.of(
        "/data")), "alarm-log", collections);

    assertThat(catalog.tables().names()).contains(TableName.of("alarm_log__signals"), TableName.of(
        "alarm_log__alarm_transition"));
    assertThat(catalog.tables().toString()).contains("alarm_log__by_signal");
  }

  @Test
  void readsDescriptorsWithoutTheFilesOfTheOptions() {
    ServiceCatalog catalog = compile(POSTGRES, "alarm", new PlantDescriptors().toCollectionsWithoutImports());

    assertThat(catalog.collectionsByName()).hasSize(4);
  }

  @Test
  void refusesACollectionWithoutADefinition() {
    assertInvalid(fail(List.of(dev.cloudeko.backend.api.v1.Collection.newBuilder().setName("alarms").build())),
        "'alarms'", "'fields'", "'descriptors'");
  }

  @Test
  void refusesAMessageThatTheDescriptorsLack() {
    dev.cloudeko.backend.api.v1.Collection project = new PlantDescriptors().toCollections().getFirst();

    assertInvalid(fail(List.of(project.toBuilder().setName("example.plant.v1.Site").build())),
        "'example.plant.v1.Site'");
  }

  @Test
  void refusesAnImportThatTheDescriptorsLack() {
    List<dev.cloudeko.backend.api.v1.Collection> collections = new PlantDescriptors()
        .changeFile(file -> file.addDependency("example/site.proto")).toCollections();

    assertInvalid(fail(collections), "'example/site.proto'", "'descriptors'");
  }

  @Test
  void refusesAFileThatImportsItself() {
    List<dev.cloudeko.backend.api.v1.Collection> collections = new PlantDescriptors()
        .changeFile(file -> file.addDependency(file.getName())).toCollections();

    assertInvalid(fail(collections), "imports itself");
  }

  static Stream<Arguments> invalidDescriptors() {
    TriggerOptions deletion = TriggerOptions.newBuilder().setName("clean").addOn(Event.EVENT_DELETE).addActions(
        ActionOptions.newBuilder().setDelete(DeleteAction.newBuilder().setMessage("example.plant.v1.Alarm"))).build();
    return Stream.of(
        argumentSet("a schema of its own", new PlantDescriptors().changeTable("Alarm", table -> table.setSchema("public")),
            "'schema'"),
        argumentSet("a table without a collection", new PlantDescriptors().changeMessage("Alarm", message -> message
            .getOptionsBuilder().clearExtension(OptionsProto.collection)), "cloudeko.backend.v1.collection"),
        argumentSet("a collection without a table", new PlantDescriptors().changeMessage("Alarm", message -> message
            .getOptionsBuilder().clearExtension(dev.cloudeko.schema.protobuf.OptionsProto.table)),
            "cloudeko.schema.v1.table"),
        argumentSet("a table trigger that deletes", new PlantDescriptors().changeTable("Alarm", table -> table.addTrigger(
            deletion)), "'clean'"),
        argumentSet("an ignored field", new PlantDescriptors().changeColumn("Alarm", "signal", column -> column.setIgnore(
            true)), "'signal'"),
        argumentSet("an action on update", new PlantDescriptors().changeColumn("Alarm", "project_id", column -> column
            .getForeignKeyBuilder().setOnUpdate(Action.ACTION_CASCADE)), "'on_update'"),
        argumentSet("an action on update of a table key", new PlantDescriptors().changeTable("Alarm", table -> table
            .addForeignKey(TableForeignKeyOptions.newBuilder().addFields("project_id").setMessage(
                "example.plant.v1.Project").setOnUpdate(Action.ACTION_CASCADE))),
            "'on_update'"),
        argumentSet("a second key field", new PlantDescriptors().changeColumn("Alarm", "signal", column -> column
            .setPrimaryKey(true)), "'signal'"),
        argumentSet("no id", new PlantDescriptors().withoutField("Secret", "id"), "'id'"),
        argumentSet("an id that is no key", new PlantDescriptors().changeColumn("Alarm", "id", column -> column
            .setPrimaryKey(false)), "'id'"),
        argumentSet("an id without a length", new PlantDescriptors().changeColumn("Alarm", "id", column -> column.clearText()),
            "'id'"),
        argumentSet("an id that is too long", new PlantDescriptors().changeColumn("Alarm", "id", column -> column
            .getTextBuilder().setLength(101)), "'id'"),
        argumentSet("no etag", new PlantDescriptors().withoutField("Secret", "etag"), "'etag'"),
        argumentSet("an etag that is no string", new PlantDescriptors().changeField("Secret", "etag", field -> field.setType(
            Type.TYPE_BYTES).clearOptions()), "'etag'"),
        argumentSet("a permission without a period", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(createViewRule().setPermission("read").setField("project_id"))), "'read'"),
        argumentSet("another permission without a period", new PlantDescriptors().collection("Alarm",
            collection -> collection.addPermissions("export")), "'export'"),
        argumentSet("a filter with an unknown field", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(createViewRule().setFilter("site = 'a'"))), "'site'"),
        argumentSet("a permission on an unknown field", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(createViewRule().setPermission("alarms.get").setField("site").setCollection(
                "example.plant.v1.Project"))),
            "'site'"),
        argumentSet("a permission on a field that is no relation", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(createViewRule().setPermission("alarms.get").setField("signal"))), "'signal'"),
        argumentSet("a function in a filter", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(createViewRule().setFilter("isOwner('anne')"))), "'isOwner('anne')'"),
        argumentSet("a filter that does not end", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(createViewRule().setFilter("signal = "))), "'signal = '"),
        argumentSet("a bare word in a filter", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(createViewRule().setFilter("boiler"))), "'boiler'"),
        argumentSet("a rule without an action", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(Rule.newBuilder().setEveryAccount(true))), "without an action"),
        argumentSet("a rule with an action that is not set", new PlantDescriptors().collection("Alarm",
            collection -> collection
                .addRule(createViewRule().addActions(Rule.Action.ACTION_UNSPECIFIED).setEveryAccount(true))),
            "without an action"),
        argumentSet("a rule with an unknown action", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(createViewRule().addActionsValue(99).setEveryAccount(true))), "without an action"),
        argumentSet("a repeated field with permissions", new PlantDescriptors().changeField("AlarmTransition", "project_id",
            field -> field.setLabel(Label.LABEL_REPEATED)), "'project_id'"),
        argumentSet("a parent without a field", new PlantDescriptors().collection("Project", collection -> collection
            .getParentBuilder().setCollection("example.plant.v1.Site")), "'parent"),
        argumentSet("a rule about managing something else", new PlantDescriptors().collection("Alarm",
            collection -> collection.addRule(Rule.newBuilder().addActions(Rule.Action.MANAGE).setEveryAccount(true))),
            "'MANAGE'"),
        argumentSet("a trigger with an invalid name", new PlantDescriptors().collection("Alarm",
            collection -> collection.addTriggers("On Change")), "'On Change'"),
        argumentSet("a trigger twice", new PlantDescriptors().collection("Alarm", collection -> collection.addTriggers(
            "publish")), "'publish' twice"),
        argumentSet("an expiry that is no time", new PlantDescriptors().collection("Alarm", collection -> collection
            .setExpireField("signal")), "'signal'"),
        argumentSet("an unknown expiry field", new PlantDescriptors().collection("Alarm", collection -> collection
            .setExpireField("end")), "'end'"),
        argumentSet("a reference to no collection", new PlantDescriptors().changeColumn("Alarm", "project_id",
            column -> column.getForeignKeyBuilder().setMessage("example.plant.v1.Site")), "example.plant.v1.Site"),
        argumentSet("a table trigger with an unknown field", new PlantDescriptors().changeTable("Alarm", table -> table
            .getTriggerBuilder(0).getActionsBuilder(0).getAssertBuilder().setExpression("site == ''")), "site"));
  }

  @ParameterizedTest
  @MethodSource("invalidDescriptors")
  void refuses(ExampleDescriptors descriptors, String part) {
    assertInvalid(fail(descriptors.toCollections()), part);
  }

  private static Stream<Arguments> invalidAccounts() {
    return Stream.of(
        argumentSet("no username", new PeopleDescriptors().withoutField("User", "username"), "'username'"),
        argumentSet("no email address", new PeopleDescriptors().withoutField("User", "email"), "'email'"),
        argumentSet("nothing to disable", new PeopleDescriptors().withoutField("User", "disabled"), "'disabled'"),
        argumentSet("text to disable", new PeopleDescriptors().changeField("User", "disabled", field -> field.setType(
            FieldDescriptorProto.Type.TYPE_STRING)), "'disabled'"),
        argumentSet("a display name of no text", new PeopleDescriptors().changeField("User", "display_name", field -> field
            .setType(FieldDescriptorProto.Type.TYPE_BOOL)), "'display_name'"),
        argumentSet("a long id", new PeopleDescriptors().changeColumn("User", "id", column -> column.getTextBuilder().setLength(
            64)), "at most 63"),
        argumentSet("a username without a length", new PeopleDescriptors().changeColumn("User", "username", column -> column
            .getTextBuilder().clearLength()), "'username'"),
        argumentSet("a long email address", new PeopleDescriptors().changeColumn("User", "email", column -> column
            .getTextBuilder().setLength(321)), "at most 320"),
        argumentSet("an end", new PeopleDescriptors().collection("User", collection -> collection.setExpireField(
            "create_time")), "'expire_field'"));
  }

  @ParameterizedTest
  @MethodSource("invalidAccounts")
  void refusesAccountsWith(ExampleDescriptors descriptors, String part) {
    assertInvalid(catchThrowable(() -> compile(POSTGRES, "people", descriptors.toCollections())), part);
  }

  @Test
  void readsAccountsWithoutADisplayName() {
    ServiceCatalog peopleCatalog = compile(POSTGRES, "people", new PeopleDescriptors().withoutField("User", "display_name")
        .toCollections());

    assertThat(peopleCatalog.collectionsByName().get("example.people.v1.User").isAccount()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = { "Alarms.get", "alarms", "alarms.", ".get", "alarms get", "alarms:get", "alarms#get",
      "a.23456789012345678901234567890123456789012345678901" })
  void refusesThePermission(String permission) {
    List<dev.cloudeko.backend.api.v1.Collection> collections = new PlantDescriptors()
        .collection("Alarm", collection -> collection
            .addPermissions(permission))
        .toCollections();

    assertInvalid(fail(collections), "'" + permission + "'");
  }
}
