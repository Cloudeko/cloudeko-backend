package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.NumberType;

public class NumberField extends Field<NumberField> {

  public NumberField(String name) {
    super(dev.cloudeko.backend.api.v1.Field.newBuilder().setName(name).setNumber(NumberType.getDefaultInstance()).build());
  }

  NumberField(dev.cloudeko.backend.api.v1.Field definition) {
    super(definition);
  }

  /**
   * Returns whether only whole numbers are allowed.
   *
   * @return {@code true} when only whole numbers are allowed
   */
  public boolean isInteger() {
    return definition().getNumber().getInteger();
  }

  /**
   * Sets whether only whole numbers are allowed. The default is {@code false}.
   *
   * @param integer {@code true} to allow only whole numbers
   * @return this field
   */
  public NumberField setInteger(boolean integer) {
    definition().getNumberBuilder().setInteger(integer);
    return this;
  }

  /**
   * Returns the smallest allowed number.
   *
   * @return the number, or {@code null} when there is no minimum
   */
  public Double getMin() {
    return definition().getNumber().hasMin() ? definition().getNumber().getMin() : null;
  }

  /**
   * Sets the smallest allowed number.
   *
   * @param min the number
   * @return this field
   */
  public NumberField setMin(double min) {
    definition().getNumberBuilder().setMin(min);
    return this;
  }

  /**
   * Returns the largest allowed number.
   *
   * @return the number, or {@code null} when there is no maximum
   */
  public Double getMax() {
    return definition().getNumber().hasMax() ? definition().getNumber().getMax() : null;
  }

  /**
   * Sets the largest allowed number.
   *
   * @param max the number
   * @return this field
   */
  public NumberField setMax(double max) {
    definition().getNumberBuilder().setMax(max);
    return this;
  }
}
