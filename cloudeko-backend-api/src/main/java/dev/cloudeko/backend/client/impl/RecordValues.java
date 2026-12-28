package dev.cloudeko.backend.client.impl;

import com.google.protobuf.Any;
import com.google.protobuf.FieldMask;
import dev.cloudeko.backend.api.v1.FieldTransform;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public class RecordValues<M> {

  private static final String EVERY_FIELD = "*";

  private final RecordType<M> type;
  private final Set<String> fields;
  private final Map<String, FieldTransform> transformsByField = new LinkedHashMap<>();
  private M record;

  public RecordValues(RecordType<M> type, M record, Set<String> fields) {
    this.type = type;
    this.record = record;
    this.fields = new LinkedHashSet<>(fields);
  }

  public RecordType<M> getType() {
    return type;
  }

  public void set(String field, Object value) {
    type.checkField(field);
    record = type.withValue(record, field, value);
    fields.add(field);
  }

  public void unset(String field) {
    type.checkField(field);
    record = type.withoutValue(record, field);
    fields.add(field);
  }

  public void transform(FieldTransform transform) {
    if (transformsByField.putIfAbsent(transform.getField(), transform) != null) {
      throw new IllegalArgumentException("Field '" + transform.getField() + "' is computed twice.");
    }
  }

  public Any toAny() {
    return type.pack(record);
  }

  public FieldMask toFieldMask() {
    if (fields.isEmpty() && transformsByField.isEmpty()) {
      throw new IllegalStateException("The update does not set a field.");
    }
    return FieldMask.newBuilder().addAllPaths(fields.contains(EVERY_FIELD) ? Set.of(EVERY_FIELD) : fields).build();
  }

  public Collection<FieldTransform> getTransforms() {
    return transformsByField.values();
  }
}
