package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.BooleanType;

public class BooleanField extends Field<BooleanField> {

  public BooleanField(String name) {
    super(dev.cloudeko.backend.api.v1.Field.newBuilder().setName(name).setBoolean(BooleanType.getDefaultInstance()).build());
  }

  BooleanField(dev.cloudeko.backend.api.v1.Field definition) {
    super(definition);
  }
}
