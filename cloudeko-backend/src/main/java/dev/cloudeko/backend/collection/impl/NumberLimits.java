package dev.cloudeko.backend.collection.impl;

import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.backend.api.v1.NumberType;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class NumberLimits {

  private final Optional<BigDecimal> min;
  private final Optional<BigDecimal> max;

  NumberLimits(Field definition) {
    NumberType number = definition.getNumber();
    if (!Double.isFinite(number.getMin()) || !Double.isFinite(number.getMax())) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + definition.getName() + "' has a limit"
          + " that is not a number.");
    }
    this.min = number.hasMin() ? Optional.of(BigDecimal.valueOf(number.getMin())) : Optional.empty();
    this.max = number.hasMax() ? Optional.of(BigDecimal.valueOf(number.getMax())) : Optional.empty();
  }

  boolean hasOnlyIntegers() {
    return Stream.of(min, max).flatMap(Optional::stream).allMatch(limit -> limit.stripTrailingZeros().scale() <= 0);
  }

  boolean contains(BigDecimal number) {
    return min.stream().allMatch(limit -> number.compareTo(limit) >= 0) && max.stream().allMatch(limit -> number.compareTo(
        limit) <= 0);
  }

  String toCheckExpression(String column) {
    return Stream.of(min.map(limit -> column + " >= " + limit.toPlainString()), max.map(limit -> column + " <="
        + " " + limit
            .toPlainString()))
        .flatMap(Optional::stream).collect(Collectors.joining(" AND "));
  }

  @Override
  public String toString() {
    return min.map(limit -> " from " + toText(limit)).orElse("") + max.map(limit -> " up to " + toText(limit)).orElse("");
  }

  private String toText(BigDecimal limit) {
    return limit.stripTrailingZeros().toPlainString();
  }
}
