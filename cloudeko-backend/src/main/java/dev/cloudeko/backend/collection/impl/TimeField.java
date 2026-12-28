package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import com.google.protobuf.Message;
import com.google.protobuf.Timestamp;
import com.google.protobuf.util.Timestamps;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.backend.api.v1.TimeType;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.TimestampColumn;
import java.text.ParseException;
import java.util.Optional;

record TimeField(Field definition) implements CollectionField<Message> {

  @Override
  public Type getType() {
    return Type.TYPE_MESSAGE;
  }

  @Override
  public ColumnOptions.Builder toColumnOptions(Dialect dialect) {
    TimeType time = definition.getTime();
    return ColumnOptions.newBuilder().setTimestamp(TimestampColumn.newBuilder().setDefaultNow(time.getNowOnCreate() || time
        .getNowOnUpdate())).setRewrite(time.getNowOnUpdate() ? "now()" : "");
  }

  @Override
  public Optional<Message> read(Object json) {
    try {
      return json instanceof String text ? Optional.of(Timestamps.parse(text)) : Optional.empty();
    } catch (ParseException | IllegalArgumentException _) {
      return Optional.empty();
    }
  }

  @Override
  public Object write(Message value) {
    return Timestamps.toString(Timestamp.newBuilder().mergeFrom(value).build());
  }

  @Override
  public String describeValues() {
    return "a time such as '2026-12-25T10:15:30Z'";
  }
}
