package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import java.util.Optional;

record BooleanField(Field definition) implements CollectionField<Boolean> {

  @Override
  public Type getType() {
    return Type.TYPE_BOOL;
  }

  @Override
  public ColumnOptions.Builder toColumnOptions(Dialect dialect) {
    return ColumnOptions.newBuilder();
  }

  @Override
  public Optional<Boolean> read(Object json) {
    return json instanceof Boolean value ? Optional.of(value) : Optional.empty();
  }

  @Override
  public String describeValues() {
    return "true or false";
  }
}
