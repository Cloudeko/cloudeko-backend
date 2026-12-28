package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.JsonType;

public class JsonField extends Field<JsonField> {

  public JsonField(String name) {
    super(dev.cloudeko.backend.api.v1.Field.newBuilder().setName(name).setJson(JsonType.getDefaultInstance()).build());
  }

  JsonField(dev.cloudeko.backend.api.v1.Field definition) {
    super(definition);
  }
}
