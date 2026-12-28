package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import java.math.BigDecimal;
import java.util.Optional;

record DoubleField(Field definition) implements CollectionField<Double> {

  @Override
  public Type getType() {
    return Type.TYPE_DOUBLE;
  }

  @Override
  public ColumnOptions.Builder toColumnOptions(Dialect dialect) {
    return ColumnOptions.newBuilder().setCheck(getLimits().toCheckExpression(dialect.quote(getName())));
  }

  @Override
  public Optional<Double> read(Object json) {
    return json instanceof Number number && Double.isFinite(number.doubleValue()) && getLimits().contains(new BigDecimal(number
        .toString()))
            ? Optional.of(number.doubleValue())
            : Optional.empty();
  }

  @Override
  public String describeValues() {
    return "a number" + getLimits();
  }

  private NumberLimits getLimits() {
    return new NumberLimits(definition);
  }
}
