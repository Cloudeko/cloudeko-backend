package dev.cloudeko.backend.tests.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import dev.cloudeko.aip.aip160.InvalidFilterException;
import dev.cloudeko.backend.api.v1.Rule.Action;
import dev.cloudeko.backend.collection.internal.AccessRule;
import dev.cloudeko.backend.collection.internal.Decision;
import dev.cloudeko.backend.collection.internal.Decision.EveryRecord;
import dev.cloudeko.backend.collection.internal.Decision.MatchingRecords;
import dev.cloudeko.backend.collection.internal.Decision.NoRecord;
import dev.cloudeko.backend.collection.internal.RuleFilter;
import dev.cloudeko.backend.collection.internal.RuleScope;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AccessRuleTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  private record Permissions(Set<String> calls) implements RuleScope {

    private Future<Decision> decide(String call) {
      return Future.succeededFuture(calls.contains(call) ? new EveryRecord() : new NoRecord("No " + call + "."));
    }

    @Override
    public String getSubject() {
      return "anne";
    }

    @Override
    public Future<Decision> decideOnInstallation(String permission) {
      return decide(permission);
    }

    @Override
    public Future<Decision> decideOnRecord(String permission, String field, String collection) {
      return decide(permission + " on " + field + " in " + collection);
    }
  }

  private AccessRule createRule(String permission, String field, String collection, String filter) {
    return new AccessRule(Set.of(Action.VIEW), permission, field, collection, new RuleFilter(filter));
  }

  private Decision decide(AccessRule rule, String... calls) throws TimeoutException {
    return rule.decide(new Permissions(Set.of(calls))).await(TIMEOUT);
  }

  private Decision decide(String filter) throws TimeoutException {
    return decide(createRule("", "", "", filter));
  }

  @ParameterizedTest
  @ValueSource(strings = { "", "  " })
  void letsEverybodyInWithoutAPermissionAndAFilter(String filter) throws TimeoutException {
    assertThat(decide(filter)).isEqualTo(new EveryRecord());
  }

  @Test
  void asksForThePermissionOnTheInstallation() throws TimeoutException {
    AccessRule rule = createRule("alarms.get", "", "", "");

    assertThat(decide(rule, "alarms.get")).isEqualTo(new EveryRecord());
    assertThat(decide(rule, "alarms.update")).isEqualTo(new NoRecord("No alarms.get."));
  }

  @Test
  void asksForThePermissionOnTheRecordOfAField() throws TimeoutException {
    AccessRule rule = createRule("alarms.get", "project", "projects", "");

    assertThat(decide(rule, "alarms.get on project in projects")).isEqualTo(new EveryRecord());
    assertThat(decide(rule, "alarms.get")).isEqualTo(new NoRecord("No alarms.get on project in projects."));
  }

  @Test
  void needsThePermissionAndTheFilter() throws TimeoutException {
    AccessRule rule = createRule("alarms.get", "", "", "owner = {subject}");

    assertThat(decide(rule, "alarms.get")).isEqualTo(new MatchingRecords(Filter.eq("owner", "anne")));
    assertThat(decide(rule)).isEqualTo(new NoRecord("No alarms.get."));
  }

  @Test
  void putsTheSubjectInPlaceOfItsName() throws TimeoutException {
    assertThat(decide("owner = {subject}")).isEqualTo(new MatchingRecords(Filter.eq("owner", "anne")));
    assertThat(decide("NOT owner = {subject}")).isEqualTo(new MatchingRecords(Filter.not(Filter.eq("owner", "anne"))));
    assertThat(decide("owner = {subject} OR reporter = {subject}")).isEqualTo(new MatchingRecords(Filter.or(Filter.eq("owner",
        "anne"), Filter.eq("reporter", "anne"))));
  }

  @ParameterizedTest
  @ValueSource(strings = { "owner = '{subject}'", "owner = \"{subject}\"" })
  void keepsTheNameOfTheSubjectInsideAText(String filter) throws TimeoutException {
    assertThat(decide(filter)).isEqualTo(new MatchingRecords(Filter.eq("owner", "{subject}")));
  }

  @Test
  void keepsTheOtherValues() throws TimeoutException {
    assertThat(decide("state = 'open' AND priority > 3")).isEqualTo(new MatchingRecords(Filter.and(Filter.eq("state", "open"),
        Filter.gt("priority", 3L))));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', quoteCharacter = '#', value = { "note = 'a \"b\" c' | a \"b\" c", "note = 'it\\'s' | it's",
      "note = 'a \\\"b\\\" c' | a \"b\" c", "note = 'a\\\\' | a\\", "note = \"it's\" | it's",
      "note = 'x = {subject}' | x = {subject}" })
  void takesATextInEitherQuotes(String filter, String value) throws TimeoutException {
    assertThat(decide(filter)).isEqualTo(new MatchingRecords(Filter.eq("note", value)));
  }

  @Test
  void tellsItsFields() {
    assertThat(createRule("alarms.get", "project", "projects", "owner = {subject} OR NOT (state = 'open' AND owner = 'bob')")
        .getFields()).containsExactlyInAnyOrder("project", "owner", "state");
    assertThat(createRule("alarms.get", "", "", "").getFields()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = { "boiler", "owner = ", "owner = {subject} AND", "owner = 'anne", "owner = \"anne",
      "hasPermission('alarms.get')", "isOwner('anne')", "owner > null", "a.b.c = 1" })
  void refusesATextThatIsNoFilter(String filter) {
    assertThatExceptionOfType(InvalidFilterException.class).isThrownBy(() -> new RuleFilter(filter));
  }
}
