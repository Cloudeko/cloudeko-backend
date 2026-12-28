package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.Any;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.JsonRecord;
import dev.cloudeko.backend.collection.internal.RecordFormat;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Map;

record JsonRecordFormat(Message prototype, Map<String, CollectionField<?>> fieldsByName) implements RecordFormat {

  @Override
  public Message read(Any message) {
    JsonObject record;
    try {
      record = new JsonObject(JsonRecord.parseFrom(message.getValue()).getJson());
    } catch (InvalidProtocolBufferException | DecodeException _) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'record' has no JSON object for"
          + " '" + getName() + "'.");
    }
    Message.Builder builder = prototype.newBuilderForType();
    for (Map.Entry<String, Object> entry : record) {
      CollectionField<?> field = fieldsByName.get(entry.getKey());
      if (field == null) {
        throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '" + getName() + "' has no field '" + entry
            .getKey() + "'.");
      }
      if (entry.getValue() != null && !(field.isRequired() && entry.getValue().equals(""))) {
        builder.setField(toDescriptor(field), field.read(entry.getValue()).orElseThrow(() -> new StatusException(
            GrpcStatus.INVALID_ARGUMENT,
            "Field '" + field.getName() + "' of '" + getName() + "' must be " + field.describeValues()
                + ".")));
      }
    }
    return builder.build();
  }

  @Override
  public Any write(Message record) {
    JsonObject json = new JsonObject();
    for (FieldDescriptor descriptor : record.getDescriptorForType().getFields()) {
      if (!descriptor.hasPresence() || record.hasField(descriptor)) {
        @SuppressWarnings("unchecked")
        CollectionField<Object> field = (CollectionField<Object>) fieldsByName.get(descriptor.getName());
        json.put(descriptor.getName(), field.write(record.getField(descriptor)));
      }
    }
    return Any.pack(JsonRecord.newBuilder().setCollection(getName()).setJson(json.encode()).build());
  }

  @Override
  public boolean hasZeroValues() {
    return false;
  }

  private String getName() {
    return prototype.getDescriptorForType().getFullName();
  }

  private FieldDescriptor toDescriptor(CollectionField<?> field) {
    return prototype.getDescriptorForType().findFieldByName(field.getName());
  }
}
