package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.TextType;

public class TextField extends Field<TextField> {

  public TextField(String name) {
    super(dev.cloudeko.backend.api.v1.Field.newBuilder().setName(name).setText(TextType.getDefaultInstance()).build());
  }

  TextField(dev.cloudeko.backend.api.v1.Field definition) {
    super(definition);
  }

  /**
   * Returns the maximum length.
   *
   * @return the maximum number of characters, or 0 when there is no limit
   */
  public int getMax() {
    return definition().getText().getMaxLength();
  }

  /**
   * Sets the maximum length. A field that is part of an index must have one.
   *
   * @param max the maximum number of characters, or 0 for no limit
   * @return this field
   */
  public TextField setMax(int max) {
    definition().getTextBuilder().setMaxLength(max);
    return this;
  }
}
