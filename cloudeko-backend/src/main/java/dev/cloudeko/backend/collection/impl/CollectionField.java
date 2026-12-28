package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import java.util.Optional;

interface CollectionField<T> {

  int MAX_ID_LENGTH = 100;

  Field definition();

  Type getType();

  ColumnOptions.Builder toColumnOptions(Dialect dialect);

  Optional<T> read(Object json);

  String describeValues();

  default Object write(T value) {
    return value;
  }

  default String getName() {
    return definition().getName();
  }

  default boolean isRequired() {
    return definition().getRequired();
  }
}
