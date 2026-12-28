package dev.cloudeko.backend.tests.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.params.provider.Arguments.argumentSet;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.api.v1.Collection;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.backend.client.BooleanField;
import dev.cloudeko.backend.client.NumberField;
import dev.cloudeko.backend.client.RelationField;
import dev.cloudeko.backend.client.Rule;
import dev.cloudeko.backend.client.Rule.Action;
import dev.cloudeko.backend.client.SelectField;
import dev.cloudeko.backend.client.TextField;
import dev.cloudeko.backend.collection.impl.CatalogCompilation;
import dev.cloudeko.backend.collection.internal.ServiceCatalog;
import dev.cloudeko.backend.collection.internal.ServiceSource;
import dev.cloudeko.backend.database.impl.PostgresDatabase;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CollectionFieldSetTest {

  private static final Collection SITES = createSitesCollection().toProtobuf();

  private static dev.cloudeko.backend.client.Collection createSitesCollection() {
    return new dev.cloudeko.backend.client.Collection("sites").addField(new TextField("name"));
  }

  private ServiceSource createSource(Collection... collections) {
    return new ServiceSource(List.of()).withCollections(List.of(collections));
  }

  private ServiceCatalog compile(ServiceSource source) {
    return new CatalogCompilation(new PostgresDatabase(new DatabaseOptions().setUrl("postgresql://db/backend").setUser("anne")),
        "plant", source).toCatalog();
  }

  private int getFieldNumber(ServiceSource source, String field) {
    return compile(source).collectionsByName().get("sites").getDescriptor().findFieldByName(field).getNumber();
  }

  private void assertInvalid(Throwable failure, String part) {
    assertThat(failure).isInstanceOfSatisfying(StatusException.class, status -> {
      assertThat(status.status()).as(status.message()).isEqualTo(GrpcStatus.INVALID_ARGUMENT);
      assertThat(status.message()).contains(part).endsWith(".");
    });
  }

  static Stream<Arguments> definitions() {
    return Stream.of(argumentSet("a field without a type", SITES.toBuilder().setFields(SITES.getFields().toBuilder()
        .addFields(Field.newBuilder().setName("city"))).build(), "'city'"),
        argumentSet("a collection without a name", SITES.toBuilder().clearName().build(), "'name'"),
        argumentSet("a name with capitals", SITES.toBuilder().setName("Sites").build(), "'Sites'"),
        argumentSet("a name that starts with a digit", SITES.toBuilder().setName("2sites").build(), "'2sites'"),
        argumentSet("a field with a space", createSitesCollection().addField(new BooleanField("is open")).toProtobuf(),
            "'is open'"),
        argumentSet("a field that every collection has", createSitesCollection().addField(new TextField("etag")).toProtobuf(),
            "'etag'"),
        argumentSet("a field given twice", SITES.toBuilder().setFields(SITES.getFields().toBuilder().addFields(SITES
            .getFields().getFields(0))).build(), "'name'"),
        argumentSet("a negative length", createSitesCollection().addField(new TextField("city").setMax(-1)).toProtobuf(),
            "'city'"),
        argumentSet("a limit with a fraction",
            createSitesCollection().addField(new NumberField("level").setInteger(true).setMin(0.5))
                .toProtobuf(),
            "'level'"),
        argumentSet("a limit that is no number", createSitesCollection().addField(new NumberField("level").setMax(Double.NaN))
            .toProtobuf(), "'level'"),
        argumentSet("a list without values", createSitesCollection().addField(new SelectField("state")).toProtobuf(),
            "'state'"),
        argumentSet("a list with a quote", createSitesCollection().addField(new SelectField("state", "it's")).toProtobuf(),
            "'state'"),
        argumentSet("a relation to nothing", createSitesCollection().addField(new RelationField("area", "")).toProtobuf(),
            "'area'"),
        argumentSet("an index of an unknown field", createSitesCollection().addIndex("city").toProtobuf(), "city"),
        argumentSet("a rule about an unknown field",
            createSitesCollection().addRule(new Rule(Action.LIST).setFilter("city = 'Brno'"))
                .toProtobuf(),
            "'city'"),
        argumentSet("a filter with a quote that has no end", createSitesCollection().addRule(new Rule(Action.LIST).setFilter(
            "name = 'a")).toProtobuf(), "position 7"),
        argumentSet("a rule about managing",
            createSitesCollection().addRule(new Rule(Action.MANAGE).setEveryAccount(true)).toProtobuf(),
            "'MANAGE'"),
        argumentSet("a rule without an action", createSitesCollection().addRule(new Rule().setEveryAccount(true)).toProtobuf(),
            "without an action"),
        argumentSet("a rule without a condition", createSitesCollection().addRule(new Rule(Action.LIST)).toProtobuf(),
            "'rule.every_account'"),
        argumentSet("a rule with a blank filter",
            createSitesCollection().addRule(new Rule(Action.LIST).setFilter(" ")).toProtobuf(),
            "'rule.every_account'"),
        argumentSet("a rule for every account with a permission",
            createSitesCollection().addRule(new Rule(Action.LIST).setEveryAccount(
                true).setPermission("sites.get")).toProtobuf(),
            "'rule.every_account'"),
        argumentSet("a rule for every account with a filter",
            createSitesCollection().addRule(new Rule(Action.LIST).setEveryAccount(true)
                .setFilter("name = 'a'")).toProtobuf(),
            "'rule.every_account'"),
        argumentSet("a rule with a field and no permission",
            createSitesCollection().addRule(new Rule(Action.LIST).setPermission("",
                "id").setFilter("name = 'a'")).toProtobuf(),
            "'rule.permission'"),
        argumentSet("a rule with a collection and no field",
            createSitesCollection().addRule(new Rule(Action.LIST).setPermission(
                "sites.get", "", "sites")).toProtobuf(),
            "'rule.field'"),
        argumentSet("a permission on a field that is no relation",
            createSitesCollection().addRule(new Rule(Action.LIST).setPermission(
                "sites.get", "name")).toProtobuf(),
            "'rule.collection'"),
        argumentSet("an expiry that is no time", createSitesCollection().setExpireField("name").toProtobuf(), "'name'"));
  }

  @ParameterizedTest
  @MethodSource("definitions")
  void refuses(Collection collection, String part) {
    assertInvalid(catchThrowable(() -> compile(createSource(collection))), part);
  }

  @Test
  void refusesARelationToACollectionThatNobodyHas() {
    Collection pumps = new dev.cloudeko.backend.client.Collection("pumps").addField(new RelationField("site", "sites"))
        .toProtobuf();

    assertInvalid(catchThrowable(() -> compile(createSource(pumps))), "sites");
    assertThat(compile(createSource(pumps, SITES)).collectionsByName()).containsOnlyKeys("pumps", "sites");
  }

  @Test
  void keepsTheNumberOfAField() {
    ServiceSource firstSource = createSource(
        createSitesCollection().addField(new TextField("city")).addField(new TextField("note")).toProtobuf());

    ServiceSource secondSource = firstSource
        .withCollections(List.of(createSitesCollection().addField(new TextField("note")).toProtobuf()));
    ServiceSource thirdSource = secondSource
        .withCollections(List.of(createSitesCollection().addField(new TextField("city")).addField(new TextField("note"))
            .toProtobuf()));

    assertThat(getFieldNumber(secondSource, "note")).isEqualTo(getFieldNumber(firstSource, "note"));
    assertThat(getFieldNumber(thirdSource, "note")).isEqualTo(getFieldNumber(firstSource, "note"));
    assertThat(getFieldNumber(thirdSource, "city")).isGreaterThan(getFieldNumber(firstSource, "note"));
  }

  @Test
  void isAResourceOnceARuleAsksForPermissionsOnIt() {
    dev.cloudeko.backend.client.Collection pumps = new dev.cloudeko.backend.client.Collection("pumps").addField(
        new RelationField("site", "sites"));

    assertThat(compile(createSource(SITES, pumps.toProtobuf())).collectionsByName().get("sites").isResource()).isFalse();
    assertThat(compile(createSource(SITES, pumps.addRule(new Rule(Action.LIST).setPermission("pumps.get", "site"))
        .toProtobuf()))
        .collectionsByName().get("sites").isResource()).isTrue();
  }

  @Test
  void hasThePermissionsOfItsRulesAndItsOptions() {
    Collection sites = createSitesCollection().addRule(new Rule(Action.LIST).setPermission("sites.get", "id")).addRule(new Rule(
        Action.LIST, Action.VIEW).setPermission("sites.manage")).addRule(new Rule(Action.VIEW).setFilter("name = 'a'"))
        .addPermission("sites.export").toProtobuf();

    assertThat(compile(createSource(sites)).getPermissions()).containsExactlyInAnyOrder("sites.get", "sites.manage",
        "sites.export");
  }
}
