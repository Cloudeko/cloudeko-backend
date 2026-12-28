package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.math.BigDecimal;
import java.util.Optional;

record IntegerField(Field definition) implements CollectionField<Long> {

  @Override
  public Type getType() {
    return Type.TYPE_INT64;
  }

  @Override
  public ColumnOptions.Builder toColumnOptions(Dialect dialect) {
    return ColumnOptions.newBuilder().setCheck(getLimits().toCheckExpression(dialect.quote(getName())));
  }

  @Override
  public Optional<Long> read(Object json) {
    if (!(json instanceof Number number)) {
      return Optional.empty();
    }
    BigDecimal value = new BigDecimal(number.toString()).stripTrailingZeros();
    return value.scale() <= 0 && value.toBigInteger().bitLength() < Long.SIZE && getLimits().contains(value)
        ? Optional.of(value.longValueExact())
        : Optional.empty();
  }

  @Override
  public String describeValues() {
    return "a whole number" + getLimits();
  }

  private NumberLimits getLimits() {
    NumberLimits limits = new NumberLimits(definition);
    if (!limits.hasOnlyIntegers()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + getName() + "' allows only whole numbers,"
          + " but its limit has a fraction.");
    }
    return limits;
  }
}
