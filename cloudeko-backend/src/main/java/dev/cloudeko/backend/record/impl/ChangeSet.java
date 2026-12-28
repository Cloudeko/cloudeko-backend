package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType;
import com.google.protobuf.Message;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.database.UpdateQuery;
import dev.cloudeko.database.expression.Expression;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

class ChangeSet {

  private final Map<String, Object> valuesByField = new LinkedHashMap<>();
  private final Map<FieldDescriptor, Number> amountsByField = new LinkedHashMap<>();

  void set(String field, Object value) {
    valuesByField.put(field, value);
  }

  void unset(String field) {
    valuesByField.put(field, null);
  }

  void increment(FieldDescriptor field, Number amount) {
    amountsByField.put(field, amount);
  }

  Optional<String> findText(String field) {
    return Optional.ofNullable((String) valuesByField.get(field));
  }

  boolean hasField(String field) {
    return valuesByField.containsKey(field) || amountsByField.keySet().stream().anyMatch(other -> other.getName().equals(
        field));
  }

  UpdateQuery addTo(UpdateQuery update) {
    UpdateQuery result = update;
    for (Map.Entry<String, Object> value : valuesByField.entrySet()) {
      result = value.getValue() == null
          ? result.unset(value.getKey())
          : result.set(value.getKey(), value.getValue());
    }
    for (Map.Entry<FieldDescriptor, Number> amount : amountsByField.entrySet()) {
      String field = amount.getKey().getName();
      Expression current = Expression.coalesce(Expression.column(field), Expression.value(amount.getKey()
          .getDefaultValue()));
      result = result.set(field, Expression.add(current, Expression.value(amount.getValue())));
    }
    return result;
  }

  StoredRecord applyTo(StoredRecord record) {
    Message.Builder entity = record.entity().toBuilder();
    valuesByField.forEach((name, value) -> {
      FieldDescriptor field = entity.getDescriptorForType().findFieldByName(name);
      if (value == null) {
        entity.clearField(field);
      } else {
        entity.setField(field, value);
      }
    });
    return new StoredRecord(record.collection(), entity.build());
  }

  void checkRange(StoredRecord record) {
    amountsByField.forEach((field, amount) -> {
      if (field.getJavaType() != JavaType.INT && field.getJavaType() != JavaType.LONG) {
        return;
      }
      try {
        long sum = Math.addExact(((Number) record.entity().getField(field)).longValue(), amount.longValue());
        if (field.getJavaType() == JavaType.INT) {
          Math.toIntExact(sum);
        }
      } catch (ArithmeticException _) {
        throw new StatusException(GrpcStatus.OUT_OF_RANGE, "Field '" + field.getName() + "' is out of range"
            + " after adding "
            + amount + ".");
      }
    });
  }
}
