package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import dev.cloudeko.backend.client.RecordQuery;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.database.filter.Filter;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class FilterClientDatabaseTest extends ClientDatabaseTest {

  private List<String> find(Filter filter) throws TimeoutException {
    return getIds(alarms.query().where(filter).orderBy("id").page(10, "").await(TIMEOUT).records());
  }

  private void createThreeAlarms() throws TimeoutException {
    createAlarm("a1");
    alarms.create(createAlarm("a2", "ledger").toBuilder().setState(Alarm.State.CLEARED).setOccurrenceCount(5).build()).save()
        .await(TIMEOUT);
    alarms.create(createAlarm("a3", "ledger").toBuilder().setSignal("pump/a3").setState(Alarm.State.ACKNOWLEDGED)
        .setOccurrenceCount(9).build()).save().await(TIMEOUT);
    alarms.record("a3").update().time("acknowledge_time").setNow().save().await(TIMEOUT);
  }

  @ParameterizedTest
  @ValueSource(strings = { "\" OR signal != \"", "a\\\" OR true", "line\nbreak\ttab", "%_!", "žluťoučký 🐈", "{}",
      "\u0001" })
  void keepsAValueFromChangingItsFilter(String signal) throws TimeoutException {
    createAlarm("a1");
    alarms.create(createAlarm("a2", "ledger").toBuilder().setSignal(signal).build()).save().await(TIMEOUT);

    assertThat(getIds(alarms.query().where("signal = {}", signal).page(10, "").await(TIMEOUT).records()))
        .containsExactly("a2");
    assertThat(find(Filter.eq("signal", signal))).containsExactly("a2");
  }

  @Test
  void filtersWithEveryTypeOfValue() throws TimeoutException {
    createAlarm("a1");
    alarms.record("a1").update().set("occurrence_count", 5).time("acknowledge_time").setNow().save().await(TIMEOUT);
    RecordQuery<Alarm> query = alarms.query();

    assertThat(query.where("occurrence_count = {}", 5).count().await(TIMEOUT)).isEqualTo(1);
    assertThat(query.where("occurrence_count > {}", -1L).count().await(TIMEOUT)).isEqualTo(1);
    assertThat(query.where("acknowledge_time > {}", Instant.now().minusSeconds(60)).count().await(TIMEOUT)).isEqualTo(
        1);
    assertThat(query.where("acknowledge_time > {}", Instant.now().plusSeconds(60)).count().await(TIMEOUT)).isZero();
    assertThat(query.where("state = {}", Alarm.State.ACTIVE).where("signal = {} OR signal = {}", "x", "y").count()
        .await(TIMEOUT)).isZero();
    assertThat(query.where("").count().await(TIMEOUT)).isEqualTo(1);
  }

  @Test
  void refusesAFilterThatDoesNotFitItsValues() {
    RecordQuery<Alarm> query = alarms.query();

    assertThatIllegalArgumentException().isThrownBy(() -> query.where("signal = {}")).withMessageContaining("more");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where("signal = {}", "a", "b")).withMessageContaining(
        "fewer");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where("signal = {}", "*")).withMessageContaining(
        "wildcard");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where("signal = {}", "a*")).withMessageContaining(
        "wildcard");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where("signal = {}", "a*b")).withMessageContaining(
        "wildcard");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where("signal = {}", (Object) null))
        .withMessageContaining("null");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where("signal = {}", new Object()))
        .withMessageContaining("java.lang.Object");
  }

  @Test
  void comparesAFieldWithAFilter() throws TimeoutException {
    createThreeAlarms();

    assertThat(find(Filter.eq("state", Alarm.State.CLEARED))).containsExactly("a2");
    assertThat(find(Filter.ne("state", Alarm.State.CLEARED))).containsExactly("a1", "a3");
    assertThat(find(Filter.gt("occurrence_count", 5))).containsExactly("a3");
    assertThat(find(Filter.gte("occurrence_count", 5))).containsExactly("a2", "a3");
    assertThat(find(Filter.lt("occurrence_count", 5))).containsExactly("a1");
    assertThat(find(Filter.lte("occurrence_count", 5))).containsExactly("a1", "a2");
    assertThat(find(Filter.between("occurrence_count", 1, 5))).containsExactly("a2");
    assertThat(find(Filter.isNull("acknowledge_time"))).containsExactly("a1", "a2");
    assertThat(find(Filter.isNotNull("acknowledge_time"))).containsExactly("a3");
  }

  @Test
  void matchesAPartOfATextWithAFilter() throws TimeoutException {
    createThreeAlarms();

    assertThat(find(Filter.startsWith("signal", "boiler/"))).containsExactly("a1", "a2");
    assertThat(find(Filter.endsWith("signal", "/a3"))).containsExactly("a3");
    assertThat(find(Filter.contains("signal", "iler"))).containsExactly("a1", "a2");
    assertThat(find(Filter.not(Filter.contains("signal", "iler")))).containsExactly("a3");
  }

  @Test
  void findsAValueInAListWithAFilter() throws TimeoutException {
    createThreeAlarms();

    assertThat(find(Filter.in("state", List.of(Alarm.State.ACTIVE, Alarm.State.CLEARED)))).containsExactly("a1", "a2");
    assertThat(find(Filter.nin("id", List.of("a1", "a2")))).containsExactly("a3");
    assertThat(find(Filter.in("id", List.of()))).isEmpty();
    assertThat(find(Filter.nin("id", List.of()))).containsExactly("a1", "a2", "a3");
  }

  @Test
  void combinesFilters() throws TimeoutException {
    createThreeAlarms();
    Filter open = Filter.or(Filter.eq("state", Alarm.State.ACTIVE), Filter.eq("state", Alarm.State.ACKNOWLEDGED));

    assertThat(find(Filter.and(open, Filter.eq("occurrence_count", 9)))).containsExactly("a3");
    assertThat(find(Filter.not(open))).containsExactly("a2");
    assertThat(find(Filter.and(List.of()))).containsExactly("a1", "a2", "a3");
    assertThat(find(Filter.or())).isEmpty();
    assertThat(find(Filter.or(Filter.of("id = \"a1\" OR id = \"a2\""), Filter.eq("id", "a3")))).hasSize(3);
    assertThat(alarms.query().where(open).where("occurrence_count = {}", 0).where(Filter.eq("project_id", "ledger"))
        .count().await(TIMEOUT)).isEqualTo(1);
  }

  @Test
  void changesTheRecordsOfAFilter() throws TimeoutException {
    createThreeAlarms();

    alarms.query().where(Filter.eq("state", Alarm.State.CLEARED)).delete().await(TIMEOUT);

    assertThat(find(Filter.and(List.of()))).containsExactly("a1", "a3");
  }

  @ParameterizedTest
  @ValueSource(strings = { "id = \"a1\")) OR ((id = \"a2\"", "id = \"a1\") OR (id = \"a2\"", "id = \"a1\" OR (", "id = \"", ")",
      "(" })
  void keepsTheTextOfAUserApartFromTheOtherConditions(String text) throws TimeoutException {
    createThreeAlarms();
    RecordQuery<Alarm> query = alarms.query().where("state = {}", Alarm.State.ACKNOWLEDGED);

    assertThatIllegalArgumentException().isThrownBy(() -> query.where(text)).withMessageContaining("not valid");
  }

  @ParameterizedTest
  @ValueSource(strings = { "id = 'a1')) OR ((id = 'a2'", "id = 'a1') OR (id = 'a2'", "signal = '", "signal = it's",
      "signal = 'a\\'", "signal = \"it's\" OR id = '" })
  void keepsASingleQuoteOfAUserApartFromTheOtherConditions(String text) throws TimeoutException {
    createThreeAlarms();
    RecordQuery<Alarm> query = alarms.query().where("state = 'ACKNOWLEDGED'");

    assertThatIllegalArgumentException().isThrownBy(() -> query.where(text)).withMessageContaining("not valid");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', quoteCharacter = '#', value = { "signal = 'it\\'s' | it's", "signal = \"it's\" | it's",
      "signal = 'a \"b\" c' | a \"b\" c", "signal = 'a \\\"b\\\" c' | a \"b\" c", "signal = 'a\\\\' | a\\",
      "signal = '{}' | {}", "signal = \"{}\" | {}", "signal = '\\u017elut\\u00fd' | žlutý" })
  void takesATextInEitherQuotes(String filter, String signal) throws TimeoutException {
    createAlarm("a1");
    alarms.create(createAlarm("a2", "ledger").toBuilder().setSignal(signal).build()).save().await(TIMEOUT);

    assertThat(getIds(alarms.query().where(filter).page(10, "").await(TIMEOUT).records())).containsExactly("a2");
  }

  @Test
  void takesATextBesideAValue() throws TimeoutException {
    createThreeAlarms();

    assertThat(getIds(alarms.query().where("project_id = {} AND state = 'CLEARED'", "ledger").page(10, "").await(TIMEOUT)
        .records())).containsExactly("a2");
    assertThat(alarms.query().where("signal = 'pump*'").count().await(TIMEOUT)).isEqualTo(1);
    assertThatIllegalArgumentException().isThrownBy(() -> alarms.query().where("signal = '{}'", "x")).withMessageContaining(
        "fewer");
  }

  @Test
  void readsALongText() throws TimeoutException {
    createThreeAlarms();

    assertThat(alarms.query().where("signal != '" + "\\'a".repeat(2_000) + "'").count().await(TIMEOUT)).isEqualTo(3);
  }

  @Test
  void refusesATextThatMissesAnOperand() throws TimeoutException {
    createThreeAlarms();
    RecordQuery<Alarm> query = alarms.query().where("state = {}", Alarm.State.ACKNOWLEDGED);

    assertFails(query.where("id = \"a1\" OR").where("id != null").count(), GrpcStatus.INVALID_ARGUMENT, "'OR'");
  }

  @Test
  void keepsEveryConditionOfAQuery() throws TimeoutException {
    createThreeAlarms();
    RecordQuery<Alarm> query = alarms.query().where("project_id = {}", "ledger").where("state = {}", Alarm.State.CLEARED);

    assertThat(query.where("id = \"a1\" OR id = \"a2\"").where("occurrence_count > 0").count().await(TIMEOUT)).isEqualTo(1);
    assertThat(query.where("NOT id = \"a2\"").count().await(TIMEOUT)).isZero();
    assertThat(query.where("signal = \"boiler*\"").where("id = \"a2\"").count().await(TIMEOUT)).isEqualTo(1);
  }

  @Test
  void refusesAFilterThatOnlyADatabaseUnderstands() {
    RecordQuery<Alarm> query = alarms.query();

    assertThatIllegalArgumentException().isThrownBy(() -> query.where(Filter.like("signal", "a_"))).withMessageContaining(
        "inside a database");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where(Filter.eq("missing", 1))).withMessageContaining(
        "'missing'");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where(Filter.eq("signal", "a*b"))).withMessageContaining(
        "wildcard");
    assertThatIllegalArgumentException().isThrownBy(() -> query.where(Filter.contains("signal", "*")))
        .withMessageContaining("wildcard");
  }
}
