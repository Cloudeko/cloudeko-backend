package dev.cloudeko.backend.migration.impl;

import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.schema.Column;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.Schema;
import dev.cloudeko.schema.Table;
import dev.cloudeko.schema.TableName;
import dev.cloudeko.schema.attribute.Check;
import dev.cloudeko.schema.attribute.Default;
import dev.cloudeko.schema.attribute.ForeignKey;
import dev.cloudeko.schema.attribute.Index;
import dev.cloudeko.schema.attribute.LiteralDefault;
import dev.cloudeko.schema.attribute.NotNull;
import dev.cloudeko.schema.attribute.TableAttribute;
import dev.cloudeko.schema.change.AddColumn;
import dev.cloudeko.schema.change.AddColumnAttribute;
import dev.cloudeko.schema.change.AddTableAttribute;
import dev.cloudeko.schema.change.AlterColumnType;
import dev.cloudeko.schema.change.AlterTableAttribute;
import dev.cloudeko.schema.change.TableChange;
import dev.cloudeko.schema.type.EnumType;
import dev.cloudeko.schema.type.FloatType;
import dev.cloudeko.schema.type.IntegerType;
import dev.cloudeko.schema.type.Length;
import dev.cloudeko.schema.type.TextType;
import dev.cloudeko.schema.type.Type;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

class TableRequirement {

  private static final String INEXACT_IN_DOUBLE = " NOT BETWEEN -9007199254740992 AND 9007199254740992";

  private final Collection collection;
  private final TableName table;
  private final Schema previous;
  private final Schema next;
  private final Dialect dialect;
  private final List<TableChange> changes;

  TableRequirement(Collection collection, List<TableChange> changes, Schema previous, Schema next, Dialect dialect) {
    this.collection = collection;
    this.table = changes.getFirst().table();
    this.previous = previous;
    this.next = next;
    this.dialect = dialect;
    this.changes = changes;
  }

  Future<Void> checkRecords(SqlConnection connection) {
    Future<Void> work = Future.succeededFuture();
    for (RecordRequirement requirement : changes.stream().flatMap(change -> findRequirement(change).stream()).toList()) {
      work = work.compose(_ -> checkRecords(connection, requirement));
    }
    return work;
  }

  private Future<Void> checkRecords(SqlConnection connection, RecordRequirement requirement) {
    return connection
        .query("SELECT CASE WHEN EXISTS (" + requirement.toQuery(createSourceQuery(), dialect)
            + ") THEN 1 ELSE 0 END AS is_violated")
        .execute().map(rows -> rows.iterator().next().getInteger("is_violated") == 1)
        .recover(failure -> requirement.isEnforced() ? Future.succeededFuture(false) : Future.failedFuture(failure))
        .compose(isViolated -> isViolated
            ? Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, requirement.describeViolation(collection
                .getName())))
            : Future.succeededFuture());
  }

  private Optional<RecordRequirement> findRequirement(TableChange change) {
    return switch (change) {
      case AddColumn(_, Column column) when isValueRequired(column) ->
        Optional.of(new RecordRequirement.NoRecord(column.name()));
      case AddColumnAttribute(_, String name, NotNull _) when isValueRequired(getColumn(name)) ->
        Optional.of(new RecordRequirement.Value(name));
      case AlterColumnType(_, String name, Type previousType, Type nextType) when !nextType.isAssignableFrom(previousType) ->
        Optional.of(new RecordRequirement.Conversion(name, nextType, toMismatchCondition(name, previousType, nextType)));
      case AddTableAttribute(_, TableAttribute attribute) -> findRequirement(attribute);
      case AlterTableAttribute(_, _, TableAttribute attribute) -> findRequirement(attribute);
      default -> Optional.empty();
    };
  }

  private Optional<RecordRequirement> findRequirement(TableAttribute attribute) {
    return switch (attribute) {
      case Index index when index.unique() -> Optional.of(new RecordRequirement.Unique(index));
      case Check check -> Optional.of(new RecordRequirement.Condition(check));
      case ForeignKey key -> Optional.of(new RecordRequirement.Relation(key, next.table(key.table()).orElseThrow(),
          previous.table(key.table()).isEmpty()));
      default -> Optional.empty();
    };
  }

  private String toMismatchCondition(String field, Type previousType, Type nextType) {
    String value = dialect.quote(field);
    return switch (nextType) {
      case TextType(Length.Limit(int max)) when previousType instanceof TextType -> dialect.length(value) + " > " + max;
      case EnumType nextEnum when previousType instanceof EnumType previousEnum
          && previousEnum.storage() == nextEnum.storage() ->
        value + " IN ("
            + previousEnum.values().stream()
                .filter(constant -> nextEnum.values().stream().noneMatch(nextConstant -> nextConstant.number() == constant
                    .number()))
                .map(constant -> dialect.string(previousEnum.storage().literal(constant))).collect(Collectors.joining(
                    ", "))
            + ")";
      case FloatType(FloatType.Size size) when previousType instanceof IntegerType && size == FloatType.Size.FLOAT64 -> value
          + INEXACT_IN_DOUBLE;
      case IntegerType(IntegerType.Size size) when previousType instanceof FloatType && size == IntegerType.Size.INT64 -> value
          + INEXACT_IN_DOUBLE + " OR " + value + " <> FLOOR(" + value + ")";
      default -> throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Collection '" + collection.getName() + "' cannot"
          + " change the type of the field '" + field + "' from '" + previousType + "' to '" + nextType + "'. Use a field with"
          + " another name, or save the collection without the field first, which deletes its values.");
    };
  }

  private boolean isValueRequired(Column column) {
    return column.needsFill() && !collection.format().hasZeroValues();
  }

  private Column getColumn(String name) {
    return next.table(table).orElseThrow().column(name).orElseThrow();
  }

  private String createSourceQuery() {
    Table currentTable = previous.table(table).orElseThrow();
    List<String> columns = next.table(table).orElseThrow().columns().stream().map(column -> currentTable.columnById(column.id())
        .map(previousColumn -> "current_entity." + dialect.quote(previousColumn.name()))
        .orElseGet(() -> toDefaultExpression(column)) + " AS "
        + dialect.quote(
            column.name()))
        .toList();
    return "(SELECT " + String.join(", ", columns) + " FROM " + dialect.quote(table) + " current_entity) entity";
  }

  private String toDefaultExpression(Column column) {
    return column.needsFill()
        ? new LiteralDefault(column.type().zero()).sql(dialect, column)
        : column.attribute(Default.class).map(value -> value.sql(dialect, column)).orElse("NULL");
  }
}
