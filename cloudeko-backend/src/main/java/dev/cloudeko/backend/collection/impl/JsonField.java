package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.JsonColumn;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.Optional;

record JsonField(Field definition) implements CollectionField<String> {

  @Override
  public Type getType() {
    return Type.TYPE_STRING;
  }

  @Override
  public ColumnOptions.Builder toColumnOptions(Dialect dialect) {
    return ColumnOptions.newBuilder().setJson(JsonColumn.getDefaultInstance());
  }

  @Override
  public Optional<String> read(Object json) {
    return json instanceof JsonObject || json instanceof JsonArray ? Optional.of(Json.encode(json)) : Optional.empty();
  }

  @Override
  public Object write(String value) {
    return Json.decodeValue(value);
  }

  @Override
  public String describeValues() {
    return "a JSON object or array";
  }
}
