package dev.cloudeko.backend.client.impl;

import dev.cloudeko.aip.aip160.InvalidFilterException;

import dev.cloudeko.database.expression.Column;
import dev.cloudeko.database.expression.Expression;
import dev.cloudeko.database.expression.JsonKey;
import dev.cloudeko.database.expression.Value;
import dev.cloudeko.database.filter.And;
import dev.cloudeko.database.filter.Between;
import dev.cloudeko.database.filter.Compare;
import dev.cloudeko.database.filter.Filter;
import dev.cloudeko.database.filter.In;
import dev.cloudeko.database.filter.IsNull;
import dev.cloudeko.database.filter.Match;
import dev.cloudeko.database.filter.Not;
import dev.cloudeko.database.filter.Or;
import dev.cloudeko.database.filter.Text;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class FilterText {

  private static final String EVERY_RECORD = "id != null";
  private static final String NO_RECORD = "id = null";

  private final RecordType<?> type;
  private final FilterLiteral literal = new FilterLiteral();

  public FilterText(RecordType<?> type) {
    this.type = type;
  }

  public String format(String filter, Object... values) {
    return checkComplete(new FilterTemplate(filter).toFilter(values));
  }

  private String checkComplete(String filter) {
    try {
      Filter.of(filter);
      return filter;
    } catch (InvalidFilterException failure) {
      throw new IllegalArgumentException("Filter '" + filter + "' is not valid: " + failure.getMessage(), failure);
    }
  }

  public String format(Filter filter) {
    return switch (filter) {
      case And and -> joinFilters(and.operands().stream().map(this::format), " AND ", EVERY_RECORD);
      case Or or -> joinFilters(or.operands().stream().map(this::format), " OR ", NO_RECORD);
      case Not not -> "NOT (" + format(not.operand()) + ")";
      case Compare compare -> toComparison(compare.left(), compare.operator(), compare.right());
      case Between between ->
        joinFilters(Stream.of(toComparison(between.operand(), Compare.Operator.GTE, between.low()), toComparison(
            between.operand(), Compare.Operator.LTE, between.high())), " AND ", EVERY_RECORD);
      case In in when in.negated() ->
        joinFilters(in.values().stream().map(value -> toComparison(in.operand(), Compare.Operator.NE,
            Expression.value(value))), " AND ", EVERY_RECORD);
      case In in ->
        joinFilters(in.values().stream().map(value -> toComparison(in.operand(), Compare.Operator.EQ, Expression.value(
            value))), " OR ", NO_RECORD);
      case IsNull isNull -> getFieldName(isNull.operand()) + (isNull.negated() ? " != null" : " = null");
      case Match match -> getFieldName(match.operand()) + (match.negated() ? " != " : " = ") + toFieldPath(match.parts());
      case Text text -> format(text.translate(Set.of()));
      default -> throw new IllegalArgumentException("Filter '" + filter.getClass().getSimpleName()
          + "' only works inside a database, not in a query of the backend.");
    };
  }

  private String joinFilters(Stream<String> filters, String operator, String none) {
    return filters.collect(Collectors.collectingAndThen(Collectors.toList(), texts -> texts.isEmpty()
        ? none
        : "(" + String.join(operator, texts) + ")"));
  }

  private String toComparison(Expression left, Compare.Operator operator, Expression right) {
    if (!(right instanceof Value(Object value))) {
      throw new IllegalArgumentException("A filter compares field '" + getFieldName(left) + "' with something other"
          + " than a value.");
    }
    return getFieldName(left) + switch (operator) {
      case EQ -> " = ";
      case NE -> " != ";
      case GT -> " > ";
      case GTE -> " >= ";
      case LT -> " < ";
      case LTE -> " <= ";
    } + literal.toLiteral(value);
  }

  private String getFieldName(Expression operand) {
    return switch (operand) {
      case Column(String name) -> checkField(name);
      case JsonKey(String name, String key) -> checkField(name) + "." + literal.quote(key);
      default -> throw new IllegalArgumentException("A filter compares a field or a key of it, not"
          + " '" + operand.getClass()
              .getSimpleName()
          + "'.");
    };
  }

  private String checkField(String name) {
    type.checkField(name);
    return name;
  }

  private String toFieldPath(List<String> parts) {
    if (parts.stream().anyMatch(part -> part.contains("*"))) {
      throw new IllegalArgumentException("A string value of a filter must not contain '*', which is a wildcard.");
    }
    return literal.quote(String.join("*", parts));
  }
}
