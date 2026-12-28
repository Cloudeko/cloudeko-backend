package dev.cloudeko.backend.client.impl;

import com.google.protobuf.Any;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import com.google.protobuf.ProtocolMessageEnum;
import com.google.protobuf.Timestamp;
import com.google.protobuf.util.Durations;
import dev.cloudeko.backend.api.v1.FieldTransform;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

public class MessageType<M extends Message> implements RecordType<M> {

  private final M prototype;

  public MessageType(M prototype) {
    this.prototype = prototype;
  }

  @Override
  public String getName() {
    return prototype.getDescriptorForType().getFullName();
  }

  @Override
  public void checkField(String field) {
    getField(field);
  }

  @Override
  @SuppressWarnings("unchecked")
  public M createRecord() {
    return (M) prototype.getDefaultInstanceForType();
  }

  @Override
  @SuppressWarnings("unchecked")
  public M withValue(M record, String field, Object value) {
    FieldDescriptor descriptor = getField(field);
    try {
      return (M) record.toBuilder().setField(descriptor, value instanceof List<?> values
          ? values.stream().map(element -> toProtobuf(descriptor, element)).toList()
          : toProtobuf(descriptor, value)).build();
    } catch (ClassCastException | NullPointerException | IllegalArgumentException _) {
      throw new IllegalArgumentException("Field '" + field + "' is of the type '" + descriptor.getType().name()
          .toLowerCase(Locale.ROOT) + "' and does not accept this value.");
    }
  }

  @Override
  @SuppressWarnings("unchecked")
  public M withoutValue(M record, String field) {
    return (M) record.toBuilder().clearField(getField(field)).build();
  }

  @Override
  public String getId(M record) {
    return (String) record.getField(getField("id"));
  }

  @Override
  public String getEtag(M record) {
    return (String) record.getField(getField("etag"));
  }

  @Override
  public Any pack(M record) {
    return Any.pack(record);
  }

  @Override
  public M unpack(Any any) {
    try {
      return any.unpackSameTypeAs(prototype);
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("The backend returned a record that is not a '" + getName() + "'.", failure);
    }
  }

  @Override
  public boolean matches(Any any) {
    return any.isSameTypeAs(prototype);
  }

  @Override
  public void checkString(String field) {
    getFieldOfType(field, "string", JavaType.STRING);
  }

  @Override
  public void checkTime(String field) {
    FieldDescriptor descriptor = getFieldOfType(field, "time", JavaType.MESSAGE);
    if (!descriptor.getMessageType().getFullName().equals(Timestamp.getDescriptor().getFullName())) {
      throw new IllegalArgumentException("Field '" + field + "' is not a time.");
    }
  }

  @Override
  public void checkNumber(String field) {
    getFieldOfType(field, "number", JavaType.INT, JavaType.LONG, JavaType.FLOAT, JavaType.DOUBLE);
  }

  @Override
  public FieldTransform toIncrement(String field, BigDecimal amount) {
    JavaType type = getField(field).getJavaType();
    if (type == JavaType.FLOAT || type == JavaType.DOUBLE) {
      return FieldTransform.newBuilder().setField(field).setIncrementDouble(amount.doubleValue()).build();
    }
    if (amount.stripTrailingZeros().scale() > 0) {
      throw new IllegalArgumentException("Field '" + field + "' allows only whole numbers, not " + amount + ".");
    }
    return FieldTransform.newBuilder().setField(field).setIncrement(amount.longValueExact()).build();
  }

  private FieldDescriptor getField(String name) {
    FieldDescriptor field = prototype.getDescriptorForType().findFieldByName(name);
    if (field == null) {
      throw new IllegalArgumentException("Message '" + getName() + "' has no field '" + name + "'.");
    }
    return field;
  }

  private FieldDescriptor getFieldOfType(String name, String kind, JavaType... types) {
    FieldDescriptor field = getField(name);
    if (field.isRepeated() || !List.of(types).contains(field.getJavaType())) {
      throw new IllegalArgumentException("Field '" + name + "' is not a " + kind + ".");
    }
    return field;
  }

  private Object toProtobuf(FieldDescriptor field, Object value) {
    return switch (value) {
      case ProtocolMessageEnum constant -> constant.getValueDescriptor();
      case Instant time -> Timestamp.newBuilder().setSeconds(time.getEpochSecond()).setNanos(time.getNano()).build();
      case Duration duration -> Durations.fromNanos(duration.toNanos());
      case Integer number when field.getJavaType() == JavaType.LONG -> number.longValue();
      case Integer number when field.getJavaType() == JavaType.DOUBLE -> number.doubleValue();
      case Float number when field.getJavaType() == JavaType.DOUBLE -> number.doubleValue();
      default -> value;
    };
  }
}
