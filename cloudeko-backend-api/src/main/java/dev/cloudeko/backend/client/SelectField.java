package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.SelectType;
import java.util.List;

public class SelectField extends Field<SelectField> {

  public SelectField(String name, String... values) {
    super(dev.cloudeko.backend.api.v1.Field.newBuilder().setName(name)
        .setSelect(SelectType.newBuilder().addAllValues(List.of(values))).build());
  }

  SelectField(dev.cloudeko.backend.api.v1.Field definition) {
    super(definition);
  }

  /**
   * Returns the allowed values.
   *
   * @return the values
   */
  public List<String> getValues() {
    return definition().getSelect().getValuesList();
  }

  /**
   * Adds an allowed value.
   *
   * @param value the value, with at most 100 characters and without quotes or backslashes
   * @return this field
   */
  public SelectField addValue(String value) {
    definition().getSelectBuilder().addValues(value);
    return this;
  }
}
