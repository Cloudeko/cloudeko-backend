package dev.cloudeko.backend.client.impl;

import com.google.protobuf.Any;
import dev.cloudeko.backend.api.v1.FieldTransform;
import java.math.BigDecimal;

public interface RecordType<M> {

  String getName();

  void checkField(String field);

  M createRecord();

  M withValue(M record, String field, Object value);

  M withoutValue(M record, String field);

  String getId(M record);

  String getEtag(M record);

  Any pack(M record);

  M unpack(Any any);

  boolean matches(Any any);

  default void checkString(String field) {
    checkField(field);
  }

  default void checkTime(String field) {
    checkField(field);
  }

  default void checkNumber(String field) {
    checkField(field);
  }

  FieldTransform toIncrement(String field, BigDecimal amount);

  default M withEtag(M record, M read) {
    return withValue(withValue(record, "id", getId(read)), "etag", getEtag(read));
  }
}
