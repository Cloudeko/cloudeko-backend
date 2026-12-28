package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import dev.cloudeko.backend.client.Collection;
import dev.cloudeko.backend.client.Rule;
import dev.cloudeko.backend.client.Rule.Action;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class RuleTest {

  private static final Rule READ = new Rule(Action.LIST, Action.VIEW).setPermission("sites.get", "area", "areas")
      .setFilter("state = 'open'");
  private static final Rule OWN = new Rule(Action.UPDATE).setFilter("owner = {subject}");

  @Test
  void returnsWhatWasSet() {
    Rule rule = new Rule(READ.toProtobuf());

    assertThat(rule.getActions()).containsExactly(Action.LIST, Action.VIEW);
    assertThat(rule.getPermission()).isEqualTo("sites.get");
    assertThat(rule.getField()).isEqualTo("area");
    assertThat(rule.getCollection()).isEqualTo("areas");
    assertThat(rule.getFilter()).isEqualTo("state = 'open'");
    assertThat(rule.isEveryAccount()).isFalse();
    assertThat(new Rule(Action.LIST).setEveryAccount(true).isEveryAccount()).isTrue();
  }

  @ParameterizedTest
  @EnumSource(Action.class)
  void hasEveryActionOfTheBackend(Action action) {
    assertThat(new Rule(new Rule(action).toProtobuf()).getActions()).containsExactly(action);
  }

  @Test
  void replacesTheFieldWithThePermission() {
    Rule rule = new Rule(READ.toProtobuf()).setPermission("sites.export");

    assertThat(rule.getPermission()).isEqualTo("sites.export");
    assertThat(rule.getField()).isEmpty();
    assertThat(rule.getCollection()).isEmpty();
  }

  @Test
  void refusesAMissingPermission() {
    assertThatNullPointerException().isThrownBy(() -> new Rule(Action.LIST).setPermission(null)).withMessage(
        "permission");
    assertThatNullPointerException().isThrownBy(() -> new Rule(Action.LIST).setPermission("sites.get", null))
        .withMessage("field");
  }

  @Test
  void staysInTheOrderInWhichItWasAdded() {
    Collection sites = new Collection("sites").addRule(OWN).addRule(READ);

    assertThat(sites.getRules()).extracting(Rule::toProtobuf).containsExactly(OWN.toProtobuf(), READ.toProtobuf());
  }

  @Test
  void isRemovedByItsSettings() {
    Collection sites = new Collection("sites").addRule(READ).addRule(OWN);

    sites.removeRule(new Rule(Action.UPDATE).setFilter("owner = {subject}"));
    sites.removeRule(new Rule(Action.LIST).setFilter("owner = {subject}"));

    assertThat(sites.getRules()).extracting(Rule::toProtobuf).containsExactly(READ.toProtobuf());
  }

  @Test
  void doesNotChangeTheCollectionAfterwards() {
    Rule rule = new Rule(Action.UPDATE).setFilter("owner = {subject}");
    Collection sites = new Collection("sites").addRule(rule);

    rule.setFilter("owner = 'bob'");
    sites.getRules().getFirst().setFilter("owner = 'bob'");

    assertThat(sites.getRules()).extracting(Rule::getFilter).containsExactly("owner = {subject}");
  }
}
