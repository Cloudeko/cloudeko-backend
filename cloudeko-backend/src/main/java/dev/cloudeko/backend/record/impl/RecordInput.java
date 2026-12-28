package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType;
import com.google.protobuf.Duration;
import com.google.protobuf.FieldMask;
import com.google.protobuf.Timestamp;
import dev.cloudeko.backend.api.v1.FieldTransform;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

class RecordInput {

  private static final String EVERY_FIELD = "*";
  private static final int LAST_YEAR = 9999;

  private final RecordBackend records;
  private final WriteBatch batch;
  private final List<FieldTransform> transforms;

  RecordInput(RecordBackend records, WriteBatch batch, List<FieldTransform> transforms) {
    this.records = records;
    this.batch = batch;
    this.transforms = transforms;
    Set<String> fields = new HashSet<>();
    transforms.stream().map(FieldTransform::getField).filter(field -> !fields.add(field)).findFirst().ifPresent(field -> {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + field + "' has more than one transform.");
    });
  }

  StoredRecord toRecord(StoredRecord values) {
    StoredRecord record = values;
    for (FieldTransform transform : transforms) {
      FieldDescriptor field = records.getWritableField(transform.getField());
      record = record.withValue(field.getName(), computeValue(field, transform));
    }
    return record;
  }

  ChangeSet toChanges(StoredRecord values, FieldMask mask) {
    if (mask.getPathsCount() == 0 && transforms.isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'fields' is required.");
    }
    ChangeSet changes = new ChangeSet();
    Set<String> transformFields = transforms.stream().map(FieldTransform::getField).collect(Collectors.toSet());
    List<FieldDescriptor> fields = mask.getPathsList().equals(List.of(EVERY_FIELD))
        ? records.getWritableFields()
        : mask.getPathsList().stream().map(records::getWritableField).toList();
    fields.stream().filter(field -> !transformFields.contains(field.getName())).forEach(field -> {
      if (field.hasPresence() && !values.entity().hasField(field)) {
        changes.unset(field.getName());
      } else {
        changes.set(field.getName(), values.entity().getField(field));
      }
    });
    transforms.forEach(transform -> addTransform(changes, transform));
    return changes;
  }

  private void addTransform(ChangeSet changes, FieldTransform transform) {
    FieldDescriptor field = records.getWritableField(transform.getField());
    switch (transform.getTransformCase()) {
      case INCREMENT -> changes.increment(field, switch (field.getJavaType()) {
        case INT -> toInt(field, transform.getIncrement());
        case LONG -> transform.getIncrement();
        case FLOAT, DOUBLE -> (double) transform.getIncrement();
        default -> throw createTypeException(field, transform);
      });
      case INCREMENT_DOUBLE -> {
        checkType(field, transform, field.getJavaType() == JavaType.FLOAT || field.getJavaType() == JavaType.DOUBLE);
        changes.increment(field, transform.getIncrementDouble());
      }
      default -> changes.set(field.getName(), computeValue(field, transform));
    }
  }

  private Object computeValue(FieldDescriptor field, FieldTransform transform) {
    return switch (transform.getTransformCase()) {
      case SUBJECT -> {
        checkType(field, transform, field.getJavaType() == JavaType.STRING);
        yield Optional.ofNullable(batch.getUser().subject()).orElseThrow(() -> new StatusException(
            GrpcStatus.FAILED_PRECONDITION, "Field '" + field.getName() + "' cannot be set to the account that"
                + " makes the call, because a service makes it."));
      }
      case NOW_PLUS -> {
        checkType(field, transform, field.getJavaType() == JavaType.MESSAGE && field.getMessageType().getFullName()
            .equals(Timestamp.getDescriptor().getFullName()));
        yield toTimestamp(field, transform.getNowPlus());
      }
      case INCREMENT, INCREMENT_DOUBLE -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + field
          .getName() + "' cannot be incremented in a new record.");
      case TRANSFORM_NOT_SET -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + field.getName()
          + "' has a transform without an action.");
    };
  }

  private Timestamp toTimestamp(FieldDescriptor field, Duration duration) {
    try {
      Instant time = batch.getTime().plusSeconds(duration.getSeconds()).plusNanos(duration.getNanos());
      int year = time.atOffset(ZoneOffset.UTC).getYear();
      if (year >= 1 && year <= LAST_YEAR) {
        return Timestamp.newBuilder().setSeconds(time.getEpochSecond()).setNanos(time.getNano()).build();
      }
      throw new DateTimeException("The year is " + year + ".");
    } catch (DateTimeException | ArithmeticException _) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + field.getName()
          + "' must be a time between the years 1 and 9999.");
    }
  }

  private Integer toInt(FieldDescriptor field, long amount) {
    if (amount != (int) amount) {
      throw new StatusException(GrpcStatus.OUT_OF_RANGE, "Field '" + field.getName() + "' is out of range after"
          + " adding "
          + amount + ".");
    }
    return (int) amount;
  }

  private void checkType(FieldDescriptor field, FieldTransform transform, boolean isMatching) {
    if (!isMatching || field.isRepeated()) {
      throw createTypeException(field, transform);
    }
  }

  private StatusException createTypeException(FieldDescriptor field, FieldTransform transform) {
    return new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + field.getName() + "' has another type than '"
        + transform.getTransformCase().name().toLowerCase(Locale.ROOT) + "' writes.");
  }
}
