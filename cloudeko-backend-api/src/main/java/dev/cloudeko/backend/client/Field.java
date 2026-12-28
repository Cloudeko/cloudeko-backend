package dev.cloudeko.backend.client;

/**
 * One field of a {@link Collection}. There is a subclass for each type of value, such as {@link TextField} for strings
 * and {@link RelationField} for the ids of other records.
 *
 * <p>
 * The name of a field has at most 63 characters. It consists of lower-case letters, digits, and underscores, and starts
 * with a letter. A field cannot be renamed: a field with another name is a new field.
 *
 * @param <F> the subclass, which the setters return
 */
public abstract class Field<F extends Field<F>> {

  private final dev.cloudeko.backend.api.v1.Field.Builder definition;

  Field(dev.cloudeko.backend.api.v1.Field definition) {
    this.definition = definition.toBuilder();
  }

  /**
   * Returns the name of the field.
   *
   * @return the name
   */
  public String getName() {
    return definition.getName();
  }

  /**
   * Returns whether every record must have a value for this field.
   *
   * @return {@code true} when a value is required
   */
  public boolean isRequired() {
    return definition.getRequired();
  }

  /**
   * Sets whether every record must have a value for this field. An empty string does not count as a value. The default
   * is {@code false}.
   *
   * @param required {@code true} when a value is required
   * @return this field
   */
  @SuppressWarnings("unchecked")
  public F setRequired(boolean required) {
    definition.setRequired(required);
    return (F) this;
  }

  /**
   * Returns this field as the message that is sent to the backend.
   *
   * @return the message
   */
  public dev.cloudeko.backend.api.v1.Field toProtobuf() {
    return definition.build();
  }

  dev.cloudeko.backend.api.v1.Field.Builder definition() {
    return definition;
  }
}
