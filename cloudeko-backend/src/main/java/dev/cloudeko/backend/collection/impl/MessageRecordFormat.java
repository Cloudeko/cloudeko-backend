package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.Any;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import dev.cloudeko.backend.collection.internal.RecordFormat;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

record MessageRecordFormat(Message prototype) implements RecordFormat {

  private static final String TYPE_URL_PREFIX = "type.googleapis.com/";

  @Override
  public Message read(Any message) {
    String name = prototype.getDescriptorForType().getFullName();
    Message record;
    try {
      record = prototype.newBuilderForType().mergeFrom(message.getValue()).build();
    } catch (InvalidProtocolBufferException _) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'record' is not a '" + name + "'.");
    }
    if (!record.getUnknownFields().asMap().isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "The record of '" + name + "' has the field number " + record
          .getUnknownFields().asMap().keySet().iterator().next()
          + ", which the collection does not have. Save the collection with the new message first.");
    }
    return record;
  }

  @Override
  public Any write(Message record) {
    return Any.newBuilder().setTypeUrl(TYPE_URL_PREFIX + prototype.getDescriptorForType().getFullName()).setValue(record
        .toByteString()).build();
  }

  @Override
  public boolean hasZeroValues() {
    return true;
  }
}
