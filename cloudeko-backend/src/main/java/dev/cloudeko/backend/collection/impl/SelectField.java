package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.TextColumn;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

record SelectField(Field definition) implements CollectionField<String> {

  private static final int MAX_LENGTH = 100;
  private static final Pattern VALUE = Pattern.compile("[^\\p{Cntrl}'\"\\\\]{1," + MAX_LENGTH + "}");

  @Override
  public Type getType() {
    return Type.TYPE_STRING;
  }

  @Override
  public ColumnOptions.Builder toColumnOptions(Dialect dialect) {
    if (getValues().isEmpty() || !getValues().stream().allMatch(text -> VALUE.matcher(text).matches())) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + getName() + "' must have values with 1 to"
          + " " + MAX_LENGTH
          + " characters each, without quotes or backslashes.");
    }
    return ColumnOptions.newBuilder().setText(TextColumn.newBuilder().setLength(MAX_LENGTH)).setCheck(dialect.quote(getName())
        + " IN (" + String.join(", ", getValues().stream().map(dialect::string).toList()) + ")");
  }

  @Override
  public Optional<String> read(Object json) {
    return getValues().stream().filter(json::equals).findFirst();
  }

  @Override
  public String describeValues() {
    return "one of '" + String.join("', '", getValues()) + "'";
  }

  private List<String> getValues() {
    return definition.getSelect().getValuesList();
  }
}
