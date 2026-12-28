package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.Action;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.ForeignKeyOptions;
import dev.cloudeko.schema.protobuf.TextColumn;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Optional;

record RelationField(Field definition) implements CollectionField<String> {

  @Override
  public Type getType() {
    return Type.TYPE_STRING;
  }

  @Override
  public ColumnOptions.Builder toColumnOptions(Dialect dialect) {
    if (getCollection().isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + getName() + "' must name the collection"
          + " that it refers to.");
    }
    Action action = isRequired() ? Action.ACTION_UNSPECIFIED : Action.ACTION_SET_NULL;
    return ColumnOptions.newBuilder().setText(TextColumn.newBuilder().setLength(MAX_ID_LENGTH)).setForeignKey(
        ForeignKeyOptions.newBuilder().setMessage(getCollection()).setOnDelete(definition.getRelation().getCascadeDelete()
            ? Action.ACTION_CASCADE
            : action));
  }

  @Override
  public Optional<String> read(Object json) {
    return json instanceof String id && id.length() <= MAX_ID_LENGTH ? Optional.of(id) : Optional.empty();
  }

  @Override
  public String describeValues() {
    return "the id of a record of '" + getCollection() + "'";
  }

  private String getCollection() {
    return definition.getRelation().getCollection();
  }
}
