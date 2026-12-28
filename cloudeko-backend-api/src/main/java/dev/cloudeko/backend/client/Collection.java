package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.CollectionFields;
import dev.cloudeko.backend.api.v1.CollectionOptions;
import dev.cloudeko.backend.api.v1.CollectionType;
import dev.cloudeko.backend.api.v1.Index;
import dev.cloudeko.backend.api.v1.ParentOptions;
import java.util.List;
import java.util.Objects;

/**
 * The definition of a collection whose records are JSON objects.
 *
 * <p>
 * A definition has the fields of the records, indexes, and rules that say who can use the records.
 * {@link CollectionCatalog#save(CollectionDefinition...)} creates the collection in the backend:
 *
 * <pre>{@code
 * Collection alarms = new Collection("alarms")
 *     .addField(new TextField("signal").setRequired(true).setMax(200))
 *     .addField(new SelectField("state", "active", "acknowledged").setRequired(true))
 *     .addField(new RelationField("project", "projects").setCascadeDelete(true))
 *     .addUniqueIndex("project", "signal")
 *     .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("alarms.get", "project"));
 *
 * backend.collections().save(alarms);
 * }</pre>
 *
 * <p>
 * Every record also has two string fields that a definition does not mention: the {@code id}, which the backend
 * generates when a new record has none, and the {@code etag}, which changes with each write.
 *
 * <p>
 * Only services can use the records of a collection without rules. Each {@link Rule} allows accounts to use one or more
 * actions. In the example, an account can read the alarms of the projects on which it has the permission
 * {@code alarms.get}.
 *
 * @see Rule
 * @see MessageCollection
 */
public class Collection implements CollectionDefinition {

  public enum Type {

    /**
     * Records with any fields. This is the default.
     */
    BASE,

    /**
     * Accounts that people sign in with. Their records also have the fields {@code username}, {@code email}, and
     * {@code disabled}. An installation has at most one collection of this type.
     */
    ACCOUNT
  }

  private final String name;
  private final CollectionFields.Builder definition;

  public Collection(String name) {
    this.name = Objects.requireNonNull(name, "name");
    this.definition = CollectionFields.newBuilder();
  }

  public Collection(dev.cloudeko.backend.api.v1.Collection definition) {
    if (!definition.hasFields()) {
      throw new IllegalArgumentException("Collection '" + definition.getName() + "' is defined by a message,"
          + " not by fields.");
    }
    this.name = definition.getName();
    this.definition = definition.getFields().toBuilder();
  }

  @Override
  public String getName() {
    return name;
  }

  /**
   * Returns the type of the collection.
   *
   * @return the type
   */
  public Type getType() {
    return definition.getOptions().getType() == CollectionType.COLLECTION_TYPE_ACCOUNT ? Type.ACCOUNT : Type.BASE;
  }

  /**
   * Sets the type of the collection. It cannot be changed after the collection was created.
   *
   * @param type the type
   * @return this collection
   */
  public Collection setType(Type type) {
    options().setType(type == Type.ACCOUNT
        ? CollectionType.COLLECTION_TYPE_ACCOUNT
        : CollectionType.COLLECTION_TYPE_UNSPECIFIED);
    return this;
  }

  /**
   * Returns the fields. They are copies, so changing one does not change this collection. {@link #addField(Field)}
   * replaces a field.
   *
   * @return the fields, in the order in which they were added
   */
  public List<Field<?>> getFields() {
    return definition.getFieldsList().stream().<Field<?>> map(this::toField).toList();
  }

  /**
   * Adds a field, or replaces the field with the same name.
   *
   * @param field the field
   * @return this collection
   */
  public Collection addField(Field<?> field) {
    int position = findFieldIndex(field.getName());
    if (position < 0) {
      definition.addFields(field.toProtobuf());
    } else {
      definition.setFields(position, field.toProtobuf());
    }
    return this;
  }

  /**
   * Removes a field. When this is saved, the backend deletes the field with all of its values.
   *
   * @param field the name of the field
   * @return this collection
   */
  public Collection removeField(String field) {
    int position = findFieldIndex(field);
    if (position >= 0) {
      definition.removeFields(position);
    }
    return this;
  }

  /**
   * Returns the indexes.
   *
   * @return the indexes, in the order in which they were added
   */
  public List<Index> getIndexes() {
    return definition.getIndexesList();
  }

  /**
   * Adds an index, which makes it faster to filter and sort by these fields.
   *
   * @param fields the names of the fields
   * @return this collection
   */
  public Collection addIndex(String... fields) {
    definition.addIndexes(Index.newBuilder().addAllFields(List.of(fields)));
    return this;
  }

  /**
   * Adds a unique index. No two records can then have the same values in all of these fields. Records without a value
   * in one of them are not compared.
   *
   * @param fields the names of the fields
   * @return this collection
   */
  public Collection addUniqueIndex(String... fields) {
    definition.addIndexes(Index.newBuilder().addAllFields(List.of(fields)).setUnique(true));
    return this;
  }

  /**
   * Removes an index.
   *
   * @param fields the names of its fields, in the same order as in the index
   * @return this collection
   */
  public Collection removeIndex(String... fields) {
    List<Index> otherIndexes = definition.getIndexesList().stream().filter(index -> !index.getFieldsList().equals(List.of(
        fields))).toList();
    definition.clearIndexes().addAllIndexes(otherIndexes);
    return this;
  }

  /**
   * Returns the rules. They are copies, so changing one does not change this collection.
   *
   * @return the rules, in the order in which they were added
   */
  public List<Rule> getRules() {
    return definition.getOptions().getRuleList().stream().map(Rule::new).toList();
  }

  /**
   * Adds a rule, which allows accounts to use the records. Without a rule for an action, only services can use it.
   *
   * @param rule the rule
   * @return this collection
   */
  public Collection addRule(Rule rule) {
    options().addRule(rule.toProtobuf());
    return this;
  }

  /**
   * Removes a rule.
   *
   * @param rule a rule from {@link #getRules()}, or one with the same settings
   * @return this collection
   */
  public Collection removeRule(Rule rule) {
    List<dev.cloudeko.backend.api.v1.Rule> otherRules = options().getRuleList().stream().filter(other -> !other.equals(rule
        .toProtobuf())).toList();
    options().clearRule().addAllRule(otherRules);
    return this;
  }

  /**
   * Sets the parent of each record, such as the folder that a project is in. A role that is granted on the parent also
   * applies to the record. The parent cannot be changed after the collection was created.
   *
   * @param collection the name of the parent collection
   * @param field the name of the relation field that refers to the parent
   * @return this collection
   */
  public Collection setParent(String collection, String field) {
    options().setParent(ParentOptions.newBuilder().setCollection(collection).setField(field));
    return this;
  }

  /**
   * Returns the permissions that were added with {@link #addPermission(String)}.
   *
   * @return the permissions
   */
  public List<String> getPermissions() {
    return definition.getOptions().getPermissionsList();
  }

  /**
   * Declares a permission that no rule uses. The application checks it with {@link Access#hasPermission(String)} before
   * an action of its own, such as an export.
   *
   * @param permission the permission, such as {@code alarms.export}
   * @return this collection
   */
  public Collection addPermission(String permission) {
    options().addPermissions(permission);
    return this;
  }

  /**
   * Returns the names of the triggers.
   *
   * @return the names
   */
  public List<String> getTriggers() {
    return definition.getOptions().getTriggersList();
  }

  /**
   * Declares a trigger. Once this is saved, the backend stores an event for every write to the collection, until a
   * program processes it with {@link ServiceBackend#trigger(String, String)}. Declare a trigger only when a program
   * runs it, because the events are kept until then.
   *
   * @param trigger the name of the trigger, such as {@code notify}
   * @return this collection
   */
  public Collection addTrigger(String trigger) {
    options().addTriggers(trigger);
    return this;
  }

  /**
   * Removes a trigger. When this is saved, the backend deletes the events that were not processed.
   *
   * @param trigger the name of the trigger
   * @return this collection
   */
  public Collection removeTrigger(String trigger) {
    List<String> otherTriggers = getTriggers().stream().filter(other -> !other.equals(trigger)).toList();
    options().clearTriggers().addAllTriggers(otherTriggers);
    return this;
  }

  /**
   * Returns the name of the field with the time at which a record expires.
   *
   * @return the name, or an empty string when records do not expire
   */
  public String getExpireField() {
    return definition.getOptions().getExpireField();
  }

  /**
   * Sets the field with the time at which a record expires. From that time on, no call finds the record, and the
   * backend deletes it about a minute later. A record without a value in this field does not expire.
   *
   * @param field the name of a {@link TimeField}
   * @return this collection
   */
  public Collection setExpireField(String field) {
    options().setExpireField(field);
    return this;
  }

  @Override
  public dev.cloudeko.backend.api.v1.Collection toProtobuf() {
    return dev.cloudeko.backend.api.v1.Collection.newBuilder().setName(name).setFields(definition).build();
  }

  private CollectionOptions.Builder options() {
    return definition.getOptionsBuilder();
  }

  private int findFieldIndex(String field) {
    return definition.getFieldsList().stream().map(dev.cloudeko.backend.api.v1.Field::getName).toList().indexOf(field);
  }

  private Field<?> toField(dev.cloudeko.backend.api.v1.Field definition) {
    return switch (definition.getTypeCase()) {
      case TEXT -> new TextField(definition);
      case NUMBER -> new NumberField(definition);
      case BOOLEAN -> new BooleanField(definition);
      case TIME -> new TimeField(definition);
      case SELECT -> new SelectField(definition);
      case RELATION -> new RelationField(definition);
      case JSON -> new JsonField(definition);
      case TYPE_NOT_SET -> throw new IllegalArgumentException("Field '" + definition.getName() + "' has no type.");
    };
  }
}
