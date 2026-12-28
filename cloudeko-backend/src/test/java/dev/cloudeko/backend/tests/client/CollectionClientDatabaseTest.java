package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.params.provider.Arguments.argumentSet;

import dev.cloudeko.backend.client.AccountCollection;
import dev.cloudeko.backend.client.Backend;
import dev.cloudeko.backend.client.BackendClient;
import dev.cloudeko.backend.client.BackendClientOptions;
import dev.cloudeko.backend.client.BooleanField;
import dev.cloudeko.backend.client.Collection;
import dev.cloudeko.backend.client.Collection.Type;
import dev.cloudeko.backend.client.CollectionDefinition;
import dev.cloudeko.backend.client.Field;
import dev.cloudeko.backend.client.JsonField;
import dev.cloudeko.backend.client.NumberField;
import dev.cloudeko.backend.client.RecordChange;
import dev.cloudeko.backend.client.RecordCollection;
import dev.cloudeko.backend.client.RecordWrite;
import dev.cloudeko.backend.client.RelationField;
import dev.cloudeko.backend.client.Rule;
import dev.cloudeko.backend.client.Rule.Action;
import dev.cloudeko.backend.client.SelectField;
import dev.cloudeko.backend.client.ServiceBackend;
import dev.cloudeko.backend.client.TextField;
import dev.cloudeko.backend.client.TimeField;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

public abstract class CollectionClientDatabaseTest extends ClientDatabaseTest {

  private Collection createSitesCollection() {
    return new Collection("sites").addField(new TextField("name").setRequired(true).setMax(20));
  }

  private Collection createPumpsCollection() {
    return new Collection("pumps")
        .addField(new TextField("name").setRequired(true).setMax(20))
        .addField(new TextField("note"))
        .addField(new NumberField("pressure").setMin(-0.5).setMax(10))
        .addField(new NumberField("starts").setInteger(true).setMin(0))
        .addField(new BooleanField("running"))
        .addField(new TimeField("service_time"))
        .addField(new SelectField("state", "new", "in use"))
        .addField(new RelationField("site", "sites"))
        .addField(new JsonField("labels"))
        .addUniqueIndex("site", "name");
  }

  private void save(CollectionDefinition... collections) throws TimeoutException {
    backend.collections().save(collections).await(TIMEOUT);
  }

  private JsonObject create(String collection, JsonObject record) throws TimeoutException {
    return backend.collection(collection).create(record).save().await(TIMEOUT);
  }

  private JsonObject createSite(String id) {
    return new JsonObject().put("id", id).put("name", id);
  }

  private JsonObject createPump(String id) {
    return new JsonObject().put("id", id).put("name", id);
  }

  private List<String> listIds(RecordCollection<JsonObject> collection) throws TimeoutException {
    return collection.query().orderBy("id").page(100, "").await(TIMEOUT).records().stream().map(record -> record.getString(
        "id")).toList();
  }

  private Backend signInAs(String id) throws TimeoutException {
    createAccount(id);
    return connection.asSubject(signIn(id).getAccessToken());
  }

  @Test
  void createsACollectionAndItsRecords() throws TimeoutException {
    save(createSitesCollection());

    JsonObject createdRecord = create("sites", new JsonObject().put("name", "Harbour"));

    assertThat(createdRecord.fieldNames()).containsExactlyInAnyOrder("id", "etag", "name");
    assertThat(createdRecord.getString("id")).isNotEmpty();
    assertThat(backend.collection("sites").record(createdRecord.getString("id")).get().await(TIMEOUT)).isEqualTo(createdRecord);
  }

  @Test
  void keepsTheRecordsWhenTheSameCollectionIsSavedAgain() throws TimeoutException {
    save(createSitesCollection());
    create("sites", createSite("harbour"));

    save(createSitesCollection());
    save(createSitesCollection().addField(new TextField("city").setMax(50)));

    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).getString("name")).isEqualTo("harbour");
    assertThat(create("sites", createSite("depot").put("city", "Brno")).getString("city")).isEqualTo("Brno");
  }

  @Test
  void deletesAFieldWithItsValues() throws TimeoutException {
    save(createSitesCollection().addField(new TextField("city")));
    create("sites", createSite("harbour").put("city", "Brno"));

    save(createSitesCollection());

    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).fieldNames()).containsExactlyInAnyOrder(
        "id", "etag", "name");
    save(createSitesCollection().addField(new TextField("city")));
    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).containsKey("city")).isFalse();
  }

  @Test
  void deletesARelationAndKeepsBothRecords() throws TimeoutException {
    Collection areas = new Collection("areas").addField(new TextField("name"));
    save(areas, createSitesCollection().addField(new RelationField("area", "areas").setCascadeDelete(true)));
    create("areas", new JsonObject().put("id", "north"));
    create("sites", createSite("harbour").put("area", "north"));

    save(createSitesCollection());
    backend.collection("areas").record("north").delete().await(TIMEOUT);

    assertThat(listIds(backend.collection("sites"))).containsExactly("harbour");
  }

  @Test
  void refusesToDeleteAFieldThatARuleNames() throws TimeoutException {
    save(createSitesCollection().addField(new TextField("owner"))
        .addRule(new Rule(Rule.Action.VIEW).setFilter("owner = {subject}")));
    create("sites", createSite("harbour").put("owner", "anne"));

    assertFails(
        backend.collections().save(createSitesCollection().addRule(new Rule(Rule.Action.VIEW).setFilter("owner = {subject}"))),
        GrpcStatus.INVALID_ARGUMENT, "owner");

    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).getString("owner")).isEqualTo("anne");
  }

  static Stream<Arguments> otherTypes() {
    return Stream.of(argumentSet("a number", new NumberField("extra")), argumentSet("a whole number", new NumberField(
        "extra").setInteger(true)), argumentSet("true or false", new BooleanField("extra")), argumentSet("a time",
            new TimeField("extra")),
        argumentSet("a JSON field", new JsonField("extra")));
  }

  @ParameterizedTest
  @MethodSource("otherTypes")
  void refusesAnotherTypeForAField(Field<?> other) throws TimeoutException {
    save(createSitesCollection().addField(new TextField("extra")));
    create("sites", createSite("harbour").put("extra", "1"));

    assertFails(backend.collections().save(createSitesCollection().addField(other)), GrpcStatus.FAILED_PRECONDITION, "'sites'",
        "'extra'", "another name");
    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).getString("extra")).isEqualTo("1");
    save(createSitesCollection());
    save(createSitesCollection().addField(other));

    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).containsKey("extra")).isFalse();
  }

  @Test
  void shortensATextOnlyWhenEveryValueFits() throws TimeoutException {
    save(createSitesCollection().addField(new TextField("city")));
    create("sites", createSite("harbour").put("city", "Žďár"));
    create("sites", createSite("depot"));

    assertFails(backend.collections().save(createSitesCollection().addField(new TextField("city").setMax(3))),
        GrpcStatus.FAILED_PRECONDITION, "'city'");
    save(createSitesCollection().addField(new TextField("city").setMax(4)));

    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).getString("city")).isEqualTo(
        "Žďár");
    assertFails(backend.collection("sites").create(createSite("yard").put("city", "Olomouc")).save(),
        GrpcStatus.INVALID_ARGUMENT, "'city'");
  }

  @Test
  void makesANumberWholeOnlyWhenEveryValueIs() throws TimeoutException {
    save(createSitesCollection().addField(new NumberField("level")));
    create("sites", createSite("harbour").put("level", 1.5));
    create("sites", createSite("depot").put("level", -8));
    create("sites", createSite("yard"));
    Collection integerCollection = createSitesCollection().addField(new NumberField("level").setInteger(true));

    assertFails(backend.collections().save(integerCollection), GrpcStatus.FAILED_PRECONDITION, "'level'");
    backend.collection("sites").record("harbour").update().set("level", 1e300).save().await(TIMEOUT);
    assertFails(backend.collections().save(integerCollection), GrpcStatus.FAILED_PRECONDITION, "'level'");
    backend.collection("sites").record("harbour").update().set("level", 2).save().await(TIMEOUT);
    save(integerCollection);

    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).getLong("level")).isEqualTo(2);
    assertThat(backend.collection("sites").record("depot").get().await(TIMEOUT).getLong("level")).isEqualTo(-8);
    assertThat(backend.collection("sites").record("yard").get().await(TIMEOUT).containsKey("level")).isFalse();
  }

  @Test
  void letsAWholeNumberHaveFractionsOnlyWhenNoValueChanges() throws TimeoutException {
    save(createSitesCollection().addField(new NumberField("level").setInteger(true)));
    create("sites", createSite("harbour").put("level", 9_007_199_254_740_993L));

    assertFails(backend.collections().save(createSitesCollection().addField(new NumberField("level"))),
        GrpcStatus.FAILED_PRECONDITION,
        "'level'");
    backend.collection("sites").record("harbour").update().set("level", 9_007_199_254_740_992L).save().await(TIMEOUT);
    save(createSitesCollection().addField(new NumberField("level")));

    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).getDouble("level")).isEqualTo(
        9_007_199_254_740_992d);
  }

  static Stream<Arguments> requiredFields() {
    return Stream.of(argumentSet("a text", new TextField("extra").setMax(20), "x"), argumentSet("a text without a limit",
        new TextField("extra"), "x"), argumentSet("a number", new NumberField("extra"), 1.5),
        argumentSet("a whole number",
            new NumberField("extra").setInteger(true).setMin(1), 1),
        argumentSet("true or false", new BooleanField(
            "extra"), true),
        argumentSet("a list", new SelectField("extra", "x", "y"), "x"), argumentSet("a time",
            new TimeField("extra"), "2026-12-25T10:15:30Z"),
        argumentSet("a relation", new RelationField("extra",
            "areas"), "north"),
        argumentSet("a JSON field", new JsonField("extra"), new JsonObject()));
  }

  @ParameterizedTest
  @MethodSource("requiredFields")
  void addsARequiredFieldOnlyWhenThereAreNoRecords(Field<?> field, Object value) throws TimeoutException {
    Collection areas = new Collection("areas").addField(new TextField("name"));
    save(areas, createSitesCollection());
    create("areas", new JsonObject().put("id", "north"));
    create("sites", createSite("harbour"));

    assertFails(backend.collections().save(createSitesCollection().addField(field.setRequired(true))),
        GrpcStatus.FAILED_PRECONDITION,
        "'extra'");
    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).fieldNames()).containsExactlyInAnyOrder(
        "id", "etag", "name");
    backend.collection("sites").record("harbour").delete().await(TIMEOUT);
    save(createSitesCollection().addField(field.setRequired(true)));

    assertThat(create("sites", createSite("depot").put("extra", value)).getValue("extra")).isEqualTo(value);
    assertFails(backend.collection("sites").create(createSite("yard")).save(), GrpcStatus.INVALID_ARGUMENT, "'extra'");
  }

  @Test
  void makesAFieldRequiredOnceEveryRecordHasAValue() throws TimeoutException {
    save(createSitesCollection().addField(new TextField("city").setMax(50)));
    create("sites", createSite("harbour"));
    Collection requiredCollection = createSitesCollection().addField(new TextField("city").setMax(50).setRequired(true));

    assertFails(backend.collections().save(requiredCollection), GrpcStatus.FAILED_PRECONDITION);
    backend.collection("sites").record("harbour").update().set("city", "Brno").save().await(TIMEOUT);
    save(requiredCollection);

    assertThat(backend.collection("sites").record("harbour").get().await(TIMEOUT).getString("city")).isEqualTo("Brno");
    assertFails(backend.collection("sites").create(createSite("yard")).save(), GrpcStatus.INVALID_ARGUMENT, "'city'");
  }

  @Test
  void refusesALimitThatARecordBreaks() throws TimeoutException {
    save(createSitesCollection().addField(new NumberField("level")));
    create("sites", createSite("harbour").put("level", 8));

    assertFails(backend.collections().save(createSitesCollection().addField(new NumberField("level").setMax(5))),
        GrpcStatus.FAILED_PRECONDITION);
    save(createSitesCollection().addField(new NumberField("level").setMax(8)));

    assertFails(backend.collection("sites").create(createSite("yard").put("level", 9)).save(), GrpcStatus.INVALID_ARGUMENT,
        "'level'");
    assertThat(listIds(backend.collection("sites"))).containsExactly("harbour");
  }

  @Test
  void refusesARelationThatARecordBreaks() throws TimeoutException {
    Collection areas = new Collection("areas").addField(new TextField("name"));
    save(areas, createSitesCollection().addField(new TextField("area").setMax(100)));
    create("sites", createSite("harbour").put("area", "north"));

    assertFails(backend.collections().save(createSitesCollection().addField(new RelationField("area", "areas"))),
        GrpcStatus.FAILED_PRECONDITION, "'area'");
    create("areas", new JsonObject().put("id", "north"));
    save(createSitesCollection().addField(new RelationField("area", "areas")));

    assertFails(backend.collection("sites").create(createSite("yard").put("area", "south")).save(),
        GrpcStatus.FAILED_PRECONDITION);
  }

  @Test
  void letsRecordsWithoutAValueShareTheRestOfAUniqueIndex() throws TimeoutException {
    save(createSitesCollection().addField(new TextField("city").setMax(50)).addUniqueIndex("name", "city"));
    create("sites", createSite("harbour").put("name", "same"));
    create("sites", createSite("depot").put("name", "same"));
    create("sites", createSite("yard").put("name", "same").put("city", "Brno"));

    assertFails(backend.collection("sites").create(createSite("hall").put("name", "same").put("city", "Brno")).save(),
        GrpcStatus.ALREADY_EXISTS);
    assertThat(listIds(backend.collection("sites"))).containsExactly("depot", "harbour", "yard");
  }

  @Test
  void refusesAUniqueIndexThatTwoRecordsBreak() throws TimeoutException {
    save(createSitesCollection());
    create("sites", createSite("harbour").put("name", "same"));
    create("sites", createSite("depot").put("name", "same"));

    assertFails(backend.collections().save(createSitesCollection().addUniqueIndex("name")), GrpcStatus.FAILED_PRECONDITION);
    backend.collection("sites").record("depot").delete().await(TIMEOUT);
    save(createSitesCollection().addUniqueIndex("name"));

    assertFails(backend.collection("sites").create(createSite("yard").put("name", "same")).save(), GrpcStatus.ALREADY_EXISTS);
  }

  @Test
  void storesEveryTypeOfField() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());
    create("sites", createSite("harbour"));
    JsonObject pump = createPump("p1").put("note", "It's \"loud\" 🔊").put("pressure", 2.25)
        .put("starts", 9_007_199_254_740_993L)
        .put("running", false).put("service_time", "2026-12-25T10:15:30.250Z").put("state", "in use").put("site",
            "harbour")
        .put("labels", new JsonObject().put("hall", 3).put("tags", new JsonArray().add("a").add("b")));

    JsonObject createdRecord = create("pumps", pump);
    createdRecord.remove("etag");

    assertThat(createdRecord).isEqualTo(pump);
  }

  @Test
  void leavesOutWhatARecordDoesNotHave() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());

    JsonObject createdRecord = create("pumps", createPump("p1").putNull("note").put("labels", new JsonArray()));

    assertThat(createdRecord.fieldNames()).containsExactlyInAnyOrder("id", "etag", "name", "labels");
    assertThat(createdRecord.getJsonArray("labels")).isEmpty();
  }

  @Test
  void fillsInTheTimes() throws TimeoutException {
    save(createSitesCollection().addField(new TimeField("create_time").setNowOnCreate(true))
        .addField(new TimeField("update_time")
            .setNowOnUpdate(true)));

    JsonObject createdRecord = create("sites", createSite("harbour"));
    JsonObject updatedRecord = backend.collection("sites").record("harbour").update().set("name", "Harbour").save().await(
        TIMEOUT);

    assertThat(createdRecord.getInstant("create_time")).isCloseTo(Instant.now(), within(1, ChronoUnit.MINUTES));
    assertThat(updatedRecord.getInstant("create_time")).isEqualTo(createdRecord.getInstant("create_time"));
    assertThat(updatedRecord.getInstant("update_time")).isAfter(createdRecord.getInstant("update_time"));
  }

  static Stream<Arguments> wrongRecords() {
    return Stream.of(argumentSet("a required field is missing", new JsonObject(), "'name'"),
        argumentSet("a required text is empty", new JsonObject().put("name", ""), "'name'"),
        argumentSet("a text is too long", new JsonObject().put("name", "x".repeat(21)), "'name'"),
        argumentSet("a number is too small", new JsonObject().put("name", "p").put("pressure", -0.75), "'pressure'"),
        argumentSet("a number is too large", new JsonObject().put("name", "p").put("pressure", 10.5), "'pressure'"),
        argumentSet("a whole number has a fraction", new JsonObject().put("name", "p").put("starts", 1.5), "'starts'"),
        argumentSet("a number is a text", new JsonObject().put("name", "p").put("pressure", "2"), "'pressure'"),
        argumentSet("a text is a number", new JsonObject().put("name", 2), "'name'"),
        argumentSet("a condition is a text", new JsonObject().put("name", "p").put("running", "true"), "'running'"),
        argumentSet("a time has no time", new JsonObject().put("name", "p").put("service_time", "today"),
            "'service_time'"),
        argumentSet("a value is not in the list", new JsonObject().put("name", "p").put("state", "old"), "'state'"),
        argumentSet("a value has other letters than the list", new JsonObject().put("name", "p").put("state", "NEW"),
            "'state'"),
        argumentSet("a JSON field is a text", new JsonObject().put("name", "p").put("labels", "x"), "'labels'"),
        argumentSet("a field is unknown", new JsonObject().put("name", "p").put("colour", "red"), "'colour'"));
  }

  @ParameterizedTest
  @MethodSource("wrongRecords")
  void refusesARecordThatDoesNotFit(JsonObject record, String part) throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());

    assertFails(backend.collection("pumps").create(record).save(), GrpcStatus.INVALID_ARGUMENT, part);
  }

  @Test
  void refusesASecondRecordWithTheSameUniqueFields() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());
    create("sites", createSite("harbour"));
    create("pumps", createPump("p1").put("site", "harbour"));

    assertFails(backend.collection("pumps").create(createPump("p2").put("name", "p1").put("site", "harbour")).save(),
        GrpcStatus.ALREADY_EXISTS);
    assertThat(
        backend.collection("pumps").createIfAbsent(createPump("p2").put("name", "p1").put("site", "harbour")).save().await(
            TIMEOUT))
        .isNull();
  }

  @Test
  void updatesTheRecordWithTheSameUniqueFields() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());
    create("sites", createSite("harbour"));
    RecordCollection<JsonObject> pumps = backend.collection("pumps");

    pumps.upsert(new JsonObject().put("name", "p").put("site", "harbour").put("starts", 1), "site", "name").save().await(
        TIMEOUT);
    pumps.upsert(new JsonObject().put("name", "p").put("site", "harbour").put("starts", 2), "site", "name").save().await(
        TIMEOUT);

    assertThat(pumps.query().page(10, "").await(TIMEOUT).records()).singleElement().satisfies(pump -> assertThat(pump
        .getInteger("starts")).isEqualTo(2));
  }

  @Test
  void refusesARelationToNoRecord() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());

    assertFails(backend.collection("pumps").create(createPump("p1").put("site", "nowhere")).save(),
        GrpcStatus.FAILED_PRECONDITION);
  }

  @Test
  void unsetsARelationWhenItsRecordIsDeleted() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());
    create("sites", createSite("harbour"));
    create("pumps", createPump("p1").put("site", "harbour"));

    backend.collection("sites").record("harbour").delete().await(TIMEOUT);

    assertThat(backend.collection("pumps").record("p1").get().await(TIMEOUT).containsKey("site")).isFalse();
  }

  @Test
  void deletesARecordWithTheOneThatItRefersTo() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection().addField(new RelationField("site", "sites").setCascadeDelete(true)));
    create("sites", createSite("harbour"));
    create("pumps", createPump("p1").put("site", "harbour"));
    create("pumps", createPump("p2"));

    backend.collection("sites").record("harbour").delete().await(TIMEOUT);

    assertThat(listIds(backend.collection("pumps"))).containsExactly("p2");
  }

  @Test
  void refersToTheCollectionOfAMessage() throws TimeoutException {
    save(new Collection("notes").addField(new TextField("text")).addField(new RelationField("project",
        "example.plant.v1.Project").setRequired(true)));

    create("notes", new JsonObject().put("id", "n1").put("text", "x").put("project", "ledger"));

    assertThat(listIds(backend.collection("notes"))).containsExactly("n1");
    assertFails(projects.record("ledger").delete(), GrpcStatus.FAILED_PRECONDITION);
  }

  @Test
  void updatesSingleFields() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());
    create("pumps", createPump("p1").put("starts", 1).put("pressure", 1).put("note", "x"));

    JsonObject updatedRecord = backend.collection("pumps").record("p1").update().set("state", "in use")
        .set("labels", new JsonObject()
            .put("hall", 4))
        .unset("note").number("starts").increment(2).number("pressure").increment(1).time("service_time")
        .setNow().save().await(TIMEOUT);
    JsonObject incrementedRecord = backend.collection("pumps").record("p1").update().number("pressure").increment(0.5).save()
        .await(
            TIMEOUT);

    assertThat(updatedRecord.getString("state")).isEqualTo("in use");
    assertThat(updatedRecord.getJsonObject("labels")).isEqualTo(new JsonObject().put("hall", 4));
    assertThat(updatedRecord.containsKey("note")).isFalse();
    assertThat(updatedRecord.getInteger("starts")).isEqualTo(3);
    assertThat(updatedRecord.getDouble("pressure")).isEqualTo(2);
    assertThat(incrementedRecord.getDouble("pressure")).isEqualTo(2.5);
    assertFails(backend.collection("pumps").record("p1").update().number("pressure").increment(9).save(),
        GrpcStatus.INVALID_ARGUMENT, "check");
    assertThat(updatedRecord.getInstant("service_time")).isCloseTo(Instant.now(), within(1, ChronoUnit.MINUTES));
  }

  @Test
  void refusesAnUpdateOfARecordThatChangedSince() throws TimeoutException {
    save(createSitesCollection());
    JsonObject read = create("sites", createSite("harbour"));
    RecordCollection<JsonObject> sites = backend.collection("sites");

    sites.update(read.copy().put("name", "Harbour")).save().await(TIMEOUT);

    assertFails(sites.update(read.copy().put("name", "Port")).save(), GrpcStatus.ABORTED);
    assertThat(sites.record("harbour").update(site -> site.put("name", "Port")).await(TIMEOUT).getString("name")).isEqualTo(
        "Port");
  }

  @Test
  void findsRecordsByTheirFields() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());
    create("pumps", createPump("p1").put("pressure", 1.5).put("state", "new"));
    create("pumps", createPump("p2").put("pressure", 3).put("state", "in use").put("service_time", "2026-12-01T00:00:00Z"));
    RecordCollection<JsonObject> pumps = backend.collection("pumps");

    assertThat(pumps.query().where("pressure > {}", 2).first().await(TIMEOUT).getString("id")).isEqualTo("p2");
    assertThat(pumps.query().where("state = {}", "new").count().await(TIMEOUT)).isEqualTo(1);
    assertThat(pumps.query().where(Filter.in("state", List.of("new", "in use"))).count().await(TIMEOUT)).isEqualTo(2);
    assertThat(pumps.query().where("service_time < {}", Instant.parse("2026-12-02T00:00:00Z")).first().await(TIMEOUT)
        .getString("id")).isEqualTo("p2");
    assertFails(pumps.query().where("colour = {}", "red").count(), GrpcStatus.INVALID_ARGUMENT, "colour");
  }

  @Test
  void letsAnAccountReadItsOwnRecordsOnly() throws TimeoutException {
    save(createSitesCollection().addField(new TextField("owner").setMax(63)).addRule(new Rule(Action.LIST,
        Action.VIEW, Action.CREATE, Action.UPDATE).setFilter("owner = {subject}")));
    create("sites", createSite("depot").put("owner", "bob"));
    create("sites", createSite("yard"));
    RecordCollection<JsonObject> sites = signInAs("anne").collection("sites");

    sites.create(createSite("harbour")).string("owner").setSubject().save().await(TIMEOUT);

    assertThat(listIds(sites)).containsExactly("harbour");
    assertFails(sites.record("depot").get(), GrpcStatus.NOT_FOUND, "'depot'");
    assertFails(sites.create(createSite("port").put("owner", "bob")).save(), GrpcStatus.PERMISSION_DENIED);
    assertFails(sites.record("harbour").update().set("owner", "bob").save(), GrpcStatus.PERMISSION_DENIED);
    assertFails(sites.record("depot").update().set("name", "x").save(), GrpcStatus.NOT_FOUND);
    assertFails(sites.record("harbour").delete(), GrpcStatus.PERMISSION_DENIED, "'DELETE'");
  }

  @Test
  void letsEveryAccountInWithARuleForAllOfThem() throws TimeoutException {
    save(createSitesCollection().addRule(new Rule(Action.LIST).setEveryAccount(true)));
    create("sites", createSite("harbour"));

    RecordCollection<JsonObject> sites = signInAs("anne").collection("sites");

    assertThat(listIds(sites)).containsExactly("harbour");
    assertFails(sites.record("harbour").get(), GrpcStatus.PERMISSION_DENIED, "'VIEW'");
  }

  @Test
  void letsOnlyServicesInOnceTheRuleIsRemoved() throws TimeoutException {
    Rule everyAccount = new Rule(Action.LIST).setEveryAccount(true);
    save(createSitesCollection().addRule(everyAccount));
    create("sites", createSite("harbour"));
    RecordCollection<JsonObject> sites = signInAs("anne").collection("sites");
    assertThat(listIds(sites)).containsExactly("harbour");

    save(createSitesCollection().addRule(everyAccount).removeRule(everyAccount));

    assertFails(sites.query().count(), GrpcStatus.PERMISSION_DENIED, "'LIST'");
    assertThat(listIds(backend.collection("sites"))).containsExactly("harbour");
  }

  @Test
  void allowsWhatOneOfSeveralRulesAllows() throws TimeoutException {
    save(createSitesCollection().addField(new TextField("owner").setMax(63))
        .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("sites.get", "id"))
        .addRule(new Rule(Action.LIST, Action.VIEW, Action.UPDATE).setFilter("owner = {subject}"))
        .addRule(new Rule(Action.UPDATE).setPermission("sites.update")));
    create("sites", createSite("harbour").put("owner", "anne"));
    create("sites", createSite("depot").put("owner", "bob"));
    create("sites", createSite("yard"));
    createRole("viewer", "sites.get");
    createRole("editor", "sites.update");
    RecordCollection<JsonObject> sites = signInAs("anne").collection("sites");
    backend.collection("sites").record("depot").access().binding("viewer", "anne").create().await(TIMEOUT);

    assertThat(listIds(sites)).containsExactlyInAnyOrder("harbour", "depot");
    assertThat(sites.record("depot").get().await(TIMEOUT).getString("owner")).isEqualTo("bob");
    assertFails(sites.record("yard").get(), GrpcStatus.NOT_FOUND, "'yard'");
    assertThat(sites.record("harbour").update().set("name", "x").save().await(TIMEOUT).getString("name")).isEqualTo("x");
    assertFails(sites.record("depot").update().set("name", "x").save(), GrpcStatus.NOT_FOUND);
    assertFails(sites.record("harbour").update().set("owner", "bob").save(), GrpcStatus.PERMISSION_DENIED, "'UPDATE'");

    backend.access().binding("editor", "anne").create().await(TIMEOUT);

    assertThat(sites.record("depot").update().set("name", "x").save().await(TIMEOUT).getString("name")).isEqualTo("x");
    assertThat(sites.record("harbour").update().set("owner", "bob").save().await(TIMEOUT).getString("owner")).isEqualTo(
        "bob");
  }

  @Test
  void asksForPermissionsOnTheRecordOfARelation() throws TimeoutException {
    save(createSitesCollection().addRule(new Rule(Action.LIST).setPermission("sites.get", "id")),
        createPumpsCollection().addRule(new Rule(Action.LIST)
            .setPermission("pumps.get", "site")).addRule(new Rule(Action.UPDATE).setPermission("pumps.update", "site")
                .setFilter("state = 'new'")));
    create("sites", createSite("harbour"));
    create("sites", createSite("depot"));
    create("pumps", createPump("p1").put("site", "harbour").put("state", "new"));
    create("pumps", createPump("p2").put("site", "depot").put("state", "new"));
    create("pumps", createPump("p3").put("site", "harbour").put("state", "in use"));
    createRole("mechanic", "sites.get", "pumps.get", "pumps.update");
    Backend anne = signInAs("anne");
    backend.collection("sites").record("harbour").access().binding("mechanic", "anne").create().await(TIMEOUT);

    assertThat(listIds(anne.collection("sites"))).containsExactly("harbour");
    assertThat(listIds(anne.collection("pumps"))).containsExactly("p1", "p3");
    assertThat(anne.collection("pumps").record("p1").update().set("note", "x").save().await(TIMEOUT).getString("note"))
        .isEqualTo("x");
    assertFails(anne.collection("pumps").record("p2").update().set("note", "x").save(), GrpcStatus.PERMISSION_DENIED,
        "'pumps.update'");
    assertFails(anne.collection("pumps").record("p3").update().set("note", "x").save(), GrpcStatus.NOT_FOUND);
    assertFails(anne.collection("pumps").record("p1").update().set("state", "in use").save(),
        GrpcStatus.PERMISSION_DENIED);
    assertFails(anne.collection("pumps").record("p1").update().set("site", "depot").save(), GrpcStatus.PERMISSION_DENIED,
        "'pumps.update'");
  }

  @Test
  void givesARoleOnEverythingUnderARecord() throws TimeoutException {
    save(createSitesCollection().addRule(new Rule(Action.LIST).setPermission("sites.get", "id")),
        createPumpsCollection().setParent("sites", "site")
            .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("pumps.get", "id")),
        new Collection("valves").addField(
            new RelationField("pump", "pumps")).addRule(new Rule(Action.LIST).setPermission("valves.get", "pump"))
            .addRule(new Rule(Action.CREATE).setPermission("valves.create", "pump")));
    create("sites", createSite("harbour"));
    create("sites", createSite("depot"));
    create("sites", createSite("yard"));
    create("pumps", createPump("p1").put("site", "harbour"));
    create("pumps", createPump("p2").put("site", "depot"));
    create("pumps", createPump("p3").put("site", "depot"));
    create("pumps", createPump("p4").put("site", "yard"));
    for (String pump : List.of("p1", "p2", "p3", "p4")) {
      create("valves", new JsonObject().put("id", "v-" + pump).put("pump", pump));
    }
    createRole("mechanic", "pumps.get", "valves.get", "valves.create");
    Backend anne = signInAs("anne");
    backend.collection("sites").record("harbour").access().binding("mechanic", "anne").create().await(TIMEOUT);
    backend.collection("pumps").record("p2").access().binding("mechanic", "anne").create().await(TIMEOUT);

    assertThat(listIds(anne.collection("sites"))).isEmpty();
    assertThat(listIds(anne.collection("pumps"))).containsExactlyInAnyOrder("p1", "p2");
    assertThat(listIds(anne.collection("valves"))).containsExactlyInAnyOrder("v-p1", "v-p2");
    assertThat(anne.collection("pumps").record("p1").get().await(TIMEOUT).getString("site")).isEqualTo("harbour");
    assertFails(anne.collection("pumps").record("p3").get(), GrpcStatus.PERMISSION_DENIED, "'pumps.get'");
    anne.collection("valves").create(new JsonObject().put("id", "v1").put("pump", "p1")).save().await(TIMEOUT);
    assertFails(anne.collection("valves").create(new JsonObject().put("id", "v2").put("pump", "p4")).save(),
        GrpcStatus.PERMISSION_DENIED, "'valves.create'");
    assertFails(backend.collection("pumps").record("p3").update().set("site", "harbour").save(),
        GrpcStatus.INVALID_ARGUMENT, "'p3'", "'site'");

    backend.collection("sites").record("harbour").access().binding("mechanic", "anne").delete().await(TIMEOUT);

    assertThat(listIds(anne.collection("pumps"))).containsExactly("p2");
    assertThat(listIds(anne.collection("valves"))).containsExactly("v-p2");
  }

  @Test
  void setsAndClearsTheFieldsOfANewRecord() throws TimeoutException {
    save(createSitesCollection().addField(new TextField("city").setMax(50)).addField(new NumberField("level")));

    JsonObject createdRecord = backend.collection("sites").create(createSite("harbour").put("city", "Brno"))
        .set("name", "North")
        .unset("city").save().await(TIMEOUT);

    assertThat(createdRecord.getString("name")).isEqualTo("North");
    assertThat(createdRecord.getString("city", "")).isEmpty();
    assertFails(backend.collection("sites").create(createSite("depot")).number("level").increment(1).save(),
        GrpcStatus.INVALID_ARGUMENT, "'level'", "new record");
  }

  @Test
  void returnsTheDefinitionOfACollection() throws TimeoutException {
    Collection sites = createSitesCollection()
        .addRule(new Rule(Action.LIST).setPermission("sites.get", "id").setFilter("name = 'North'"))
        .addRule(new Rule(Action.VIEW).setEveryAccount(true)).addUniqueIndex("name").addTrigger("publish");
    save(sites);

    assertThat(backend.collections().collection("sites").get().await(TIMEOUT)).isInstanceOfSatisfying(Collection.class,
        collection -> assertThat(collection.toProtobuf()).isEqualTo(sites.toProtobuf()));
    assertThat(backend.collections().list().await(TIMEOUT)).extracting(CollectionDefinition::getName).contains("sites",
        "example.plant.v1.Project");
    assertFails(backend.collections().collection("pumps").get(), GrpcStatus.NOT_FOUND, "'pumps'");
  }

  @Test
  void changesADefinitionThatItRead() throws TimeoutException {
    save(createSitesCollection());

    Collection sites = (Collection) backend.collections().collection("sites").get().await(TIMEOUT);
    save(sites.addField(new BooleanField("open")));

    assertThat(create("sites", createSite("harbour").put("open", true)).getBoolean("open")).isTrue();
  }

  @Test
  void deletesACollection() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());

    assertFails(backend.collections().collection("sites").delete(), GrpcStatus.FAILED_PRECONDITION, "'pumps'");
    assertThat(backend.collections().collection("pumps").delete().await(TIMEOUT)).isTrue();
    assertThat(backend.collections().collection("pumps").delete().await(TIMEOUT)).isFalse();

    assertFails(backend.collection("pumps").query().count(), GrpcStatus.NOT_FOUND, "'pumps'");
  }

  @Test
  void leavesTheCollectionsOfOtherServicesAlone() throws TimeoutException {
    save(createSitesCollection());
    ServiceBackend other = client.connect("history").await(TIMEOUT).asService();

    assertFails(other.collections().save(createSitesCollection()), GrpcStatus.FAILED_PRECONDITION, "'sites'", "'alarm'");
    assertThat(other.collections().collection("sites").delete().await(TIMEOUT)).isFalse();
    assertThat(listIds(other.collection("sites"))).isEmpty();
  }

  @Test
  void showsTheChangesOfItsRecords() throws TimeoutException {
    save(createSitesCollection().addTrigger("publish"));
    List<RecordChange<JsonObject>> changes = new CopyOnWriteArrayList<>();
    List<RecordWrite<JsonObject>> writes = new CopyOnWriteArrayList<>();
    backend.collection("sites").query().where("name = {}", "harbour").watch().handler(changes::add);
    backend.trigger("sites", "publish").start(event -> {
      writes.add(event.write());
      return Future.succeededFuture();
    }).await(TIMEOUT);

    JsonObject createdRecord = create("sites", createSite("harbour"));
    create("sites", createSite("depot"));

    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(writes).hasSize(2));
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(changes).hasSize(1));
    assertThat(writes).first().isEqualTo(new RecordWrite.Created<>(createdRecord));
  }

  @Test
  void hasAccountsWithTheirOwnFields() throws TimeoutException {
    save(new Collection("users").setType(Type.ACCOUNT).addField(new TextField("phone").setMax(30)).addRule(new Rule(
        Action.VIEW, Action.UPDATE).setFilter("id = {subject}")));
    AccountCollection<JsonObject> users = backend.accounts("users");

    JsonObject createdRecord = users.create(new JsonObject().put("id", "anne").put("username", "Anne").put("phone", "+420 1"),
        PASSWORD).save().await(TIMEOUT);
    AccountCollection<JsonObject> ownAccounts = connection.asSubject(signIn("anne").getAccessToken()).accounts("users");
    JsonObject updatedRecord = ownAccounts.record("anne").update().set("phone", "+420 2").save().await(TIMEOUT);

    assertThat(createdRecord.getString("phone")).isEqualTo("+420 1");
    assertThat(createdRecord.getBoolean("disabled")).isFalse();
    assertThat(updatedRecord.getString("phone")).isEqualTo("+420 2");
    assertFails(ownAccounts.record("anne").update().set("username", "root").save(), GrpcStatus.PERMISSION_DENIED,
        "'MANAGE'");
    assertFails(users.create(new JsonObject().put("username", "ANNE")).save(), GrpcStatus.ALREADY_EXISTS);
    assertFails(backend.accounts("sites").create(createSite("x"), PASSWORD).save(), GrpcStatus.NOT_FOUND, "'sites'");
  }

  @Test
  void keepsTheCollectionsAcrossARestart() throws TimeoutException {
    save(createSitesCollection(), createPumpsCollection());
    create("sites", createSite("harbour"));
    client.close().await(TIMEOUT);

    stop();
    start();
    client = BackendClient.create(vertx, new BackendClientOptions().setSocket(options.getSocket()));
    backend = client.connect("alarm").await(TIMEOUT).asService();
    create("pumps", createPump("p1").put("site", "harbour"));

    assertThat(listIds(backend.collection("pumps"))).containsExactly("p1");
  }
}
