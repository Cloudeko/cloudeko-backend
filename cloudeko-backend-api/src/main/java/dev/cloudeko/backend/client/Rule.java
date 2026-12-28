package dev.cloudeko.backend.client;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * A rule of a {@link Collection}, which allows accounts to use one or more actions on its records.
 *
 * <p>
 * A rule has a permission, a filter, or both. For example, the following rules are for a collection of alarms, where
 * each alarm belongs to a project:
 *
 * <pre>{@code
 * Collection alarms = new Collection("alarms")
 *     .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("alarms.get", "project"))
 *     .addRule(new Rule(Action.UPDATE).setPermission("alarms.update", "project").setFilter("state = 'active'"))
 *     .addRule(new Rule(Action.UPDATE).setFilter("reporter = {subject}"));
 * }</pre>
 *
 * <p>
 * The first rule allows an account to read the alarms of each project on which it has the permission
 * {@code alarms.get}. An account has a permission when it has a {@linkplain RoleReference role} that contains it. The
 * second rule has both a permission and a filter, so an account can update only the active alarms of such a project.
 * With the third rule, an account can also update the alarms that it has reported.
 *
 * <p>
 * When a collection has several rules for the same action, it is enough that one of them allows it. Without a rule for
 * an action, only services can use it. Rules do not apply to services.
 *
 * <p>
 * The backend checks the rules for every call. A list contains only the records that the rules allow. A record must be
 * allowed both before and after an update, so an account cannot move a record to a project on which it does not have the
 * permission.
 *
 * @see Collection#addRule(Rule)
 * @see Access
 */
public class Rule {

  /**
   * What an account can do with a record.
   */
  public enum Action {

    /**
     * Find the record with a query, a count, or a watch.
     */
    LIST,

    /**
     * Read the record by its id.
     */
    VIEW,

    /**
     * Create the record.
     */
    CREATE,

    /**
     * Change the record.
     */
    UPDATE,

    /**
     * Delete the record.
     */
    DELETE,

    /**
     * Manage the account. This includes its username, email address, password, factors, and sessions, and whether it is
     * disabled. An account that can do this can take over the other account, so allow it only for administrators. Only
     * a collection with the type {@link Collection.Type#ACCOUNT} can have a rule with this action.
     */
    MANAGE
  }

  private final dev.cloudeko.backend.api.v1.Rule.Builder definition;

  public Rule(Action... actions) {
    this.definition = dev.cloudeko.backend.api.v1.Rule.newBuilder().addAllActions(Stream.of(actions).map(
        action -> dev.cloudeko.backend.api.v1.Rule.Action.valueOf(action.name())).toList());
  }

  public Rule(dev.cloudeko.backend.api.v1.Rule definition) {
    this.definition = definition.toBuilder();
  }

  /**
   * Returns the actions that this rule allows.
   *
   * @return the actions
   */
  public List<Action> getActions() {
    return definition.getActionsList().stream().map(action -> Action.valueOf(action.name())).toList();
  }

  /**
   * Returns the permission that the account must have.
   *
   * @return the permission, or an empty string when the rule has none
   */
  public String getPermission() {
    return definition.getPermission();
  }

  /**
   * Returns the field with the id of the record on which the account must have the permission.
   *
   * @return the name of the field, or an empty string when the permission is for the whole installation
   */
  public String getField() {
    return definition.getField();
  }

  /**
   * Returns the collection that {@link #getField()} refers to.
   *
   * @return the name of the collection, or an empty string when the field is a relation or the record itself
   */
  public String getCollection() {
    return definition.getCollection();
  }

  /**
   * Sets the permission that the account must have on the whole installation. A role on a single record is not enough.
   *
   * @param permission the permission, such as {@code users.get}. You choose the name, which has at most 50 characters
   * and at least one period
   * @return this rule
   */
  public Rule setPermission(String permission) {
    return setPermission(permission, "", "");
  }

  /**
   * Sets the permission that the account must have on a record. A role on a parent of this record, or on the whole
   * installation, counts as well.
   *
   * <p>
   * The field {@code id} means the record itself. An account cannot have a role on a record that does not exist yet. To
   * create a record, it therefore needs the permission on the parent, or on the whole installation when the collection
   * has no parent.
   *
   * @param permission the permission, such as {@code alarms.get}
   * @param field the name of the {@link RelationField} that refers to the record, such as {@code project}, or
   * {@code id}
   * @return this rule
   */
  public Rule setPermission(String permission, String field) {
    return setPermission(permission, field, "");
  }

  /**
   * Sets the permission that the account must have on a record whose id is in a field that is not a relation.
   *
   * @param permission the permission, such as {@code alarms.get}
   * @param field the name of the {@link TextField} with the id
   * @param collection the name of the collection that contains the record
   * @return this rule
   */
  public Rule setPermission(String permission, String field, String collection) {
    definition.setPermission(Objects.requireNonNull(permission, "permission"))
        .setField(Objects.requireNonNull(field, "field"))
        .setCollection(Objects.requireNonNull(collection, "collection"));
    return this;
  }

  /**
   * Returns the filter that a record must match.
   *
   * @return the filter, or an empty string when the rule has none
   */
  public String getFilter() {
    return definition.getFilter();
  }

  /**
   * Sets the filter that a record must match. It is written in the same language as the {@linkplain
   * RecordQuery##filters filter of a query}, such as {@code state = 'active' AND priority > 2}. In addition,
   * {@code {subject}} is the id of the account that makes the call. For example, {@code owner = {subject}} matches the
   * records that have this id in the field {@code owner}.
   *
   * @param filter the filter
   * @return this rule
   */
  public Rule setFilter(String filter) {
    definition.setFilter(filter);
    return this;
  }

  /**
   * Returns whether this rule allows its actions for every account.
   *
   * @return {@code true} when every account can use the actions on every record
   */
  public boolean isEveryAccount() {
    return definition.getEveryAccount();
  }

  /**
   * Sets whether this rule allows its actions for every account, on every record. Such a rule cannot have a permission
   * or a filter. The default is {@code false}. The backend then rejects a rule without a permission and without a
   * filter, so that a collection is not opened to everyone by mistake.
   *
   * @param everyAccount {@code true} to allow the actions for every account
   * @return this rule
   */
  public Rule setEveryAccount(boolean everyAccount) {
    definition.setEveryAccount(everyAccount);
    return this;
  }

  /**
   * Returns this rule as the message that is sent to the backend.
   *
   * @return the message
   */
  public dev.cloudeko.backend.api.v1.Rule toProtobuf() {
    return definition.build();
  }
}
