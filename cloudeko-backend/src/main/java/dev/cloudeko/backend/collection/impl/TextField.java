package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.TextColumn;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Optional;

record TextField(Field definition) implements CollectionField<String> {

  @Override
  public Type getType() {
    return Type.TYPE_STRING;
  }

  @Override
  public ColumnOptions.Builder toColumnOptions(Dialect dialect) {
    if (getMaxLength() < 0) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + getName() + "' has a negative length.");
    }
    return ColumnOptions.newBuilder().setText(TextColumn.newBuilder().setLength(getMaxLength())).setCheck(isRequired()
        ? dialect.quote(getName()) + " <> ''"
        : "");
  }

  @Override
  public Optional<String> read(Object json) {
    return json instanceof String text && (getMaxLength() == 0 || text.codePointCount(0, text.length()) <= getMaxLength())
        ? Optional.of(text)
        : Optional.empty();
  }

  @Override
  public String describeValues() {
    return getMaxLength() == 0 ? "a string" : "a string with at most " + getMaxLength() + " characters";
  }

  private int getMaxLength() {
    return definition.getText().getMaxLength();
  }
}
