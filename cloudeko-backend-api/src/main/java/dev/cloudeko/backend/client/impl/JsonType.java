package dev.cloudeko.backend.client.impl;

import com.google.protobuf.Any;
import com.google.protobuf.InvalidProtocolBufferException;
import dev.cloudeko.backend.api.v1.FieldTransform;
import dev.cloudeko.backend.api.v1.JsonRecord;
import io.vertx.core.json.JsonObject;
import java.math.BigDecimal;
import java.util.Objects;

public class JsonType implements RecordType<JsonObject> {

  private final String collection;

  public JsonType(String collection) {
    this.collection = Objects.requireNonNull(collection, "collection");
  }

  @Override
  public String getName() {
    return collection;
  }

  @Override
  public void checkField(String field) {
    if (field.isEmpty()) {
      throw new IllegalArgumentException("The name of a field must not be empty.");
    }
  }

  @Override
  public JsonObject createRecord() {
    return new JsonObject();
  }

  @Override
  public JsonObject withValue(JsonObject record, String field, Object value) {
    return record.copy().put(field, value);
  }

  @Override
  public JsonObject withoutValue(JsonObject record, String field) {
    return record.copy().putNull(field);
  }

  @Override
  public String getId(JsonObject record) {
    return record.getString("id", "");
  }

  @Override
  public String getEtag(JsonObject record) {
    return record.getString("etag", "");
  }

  @Override
  public Any pack(JsonObject record) {
    return Any.pack(JsonRecord.newBuilder().setCollection(collection).setJson(record.encode()).build());
  }

  @Override
  public JsonObject unpack(Any any) {
    return new JsonObject(read(any).getJson());
  }

  @Override
  public boolean matches(Any any) {
    return any.is(JsonRecord.class) && read(any).getCollection().equals(collection);
  }

  @Override
  public FieldTransform toIncrement(String field, BigDecimal amount) {
    FieldTransform.Builder transform = FieldTransform.newBuilder().setField(field);
    return amount.stripTrailingZeros().scale() > 0
        ? transform.setIncrementDouble(amount.doubleValue()).build()
        : transform.setIncrement(amount.longValueExact()).build();
  }

  private JsonRecord read(Any any) {
    try {
      return any.unpack(JsonRecord.class);
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("The backend returned a record that is not a JSON object of"
          + " '" + collection + "'.",
          failure);
    }
  }
}
