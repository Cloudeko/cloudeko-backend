package dev.cloudeko.backend.migration.impl;

import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.Table;
import dev.cloudeko.schema.attribute.Check;
import dev.cloudeko.schema.attribute.ForeignKey;
import dev.cloudeko.schema.attribute.Index;
import dev.cloudeko.schema.type.Type;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Something that must be true for the existing records before their table can change.
 *
 * <p>
 * The database itself stops most changes that violate a requirement. It does not do this when {@link #isEnforced}
 * returns {@code false}. The change must then not run when the query of the requirement fails, because it could lose
 * values.
 */
sealed interface RecordRequirement {

  String toQuery(String source, Dialect dialect);

  String describeViolation(String collection);

  default boolean isEnforced() {
    return true;
  }

  record NoRecord(String field) implements RecordRequirement {

    @Override
    public String toQuery(String source, Dialect dialect) {
      return "SELECT 1 FROM " + source;
    }

    @Override
    public String describeViolation(String collection) {
      return "Collection '" + collection + "' has records, which have no value for the new field '" + field + "'.";
    }
  }

  record Value(String field) implements RecordRequirement {

    @Override
    public String toQuery(String source, Dialect dialect) {
      return "SELECT 1 FROM " + source + " WHERE " + dialect.quote(field) + " IS NULL";
    }

    @Override
    public String describeViolation(String collection) {
      return "Collection '" + collection + "' has a record without a value for the field '" + field + "'.";
    }
  }

  record Unique(Index index) implements RecordRequirement {

    @Override
    public String toQuery(String source, Dialect dialect) {
      List<String> columns = index.columns().stream().map(dialect::quote).toList();
      String rows = index.rows().map(condition -> "(" + condition + ") AND ", () -> "");
      return "SELECT 1 FROM " + source + " WHERE " + rows + String.join(" AND ", columns.stream().map(
          column -> column + " IS NOT NULL").toList()) + " GROUP BY " + String.join(", ", columns) + " HAVING COUNT(*) > 1";
    }

    @Override
    public String describeViolation(String collection) {
      return "Collection '" + collection + "' has records with the same '" + String.join("', '", index.columns()) + "'.";
    }
  }

  record Condition(Check check) implements RecordRequirement {

    @Override
    public String toQuery(String source, Dialect dialect) {
      return "SELECT 1 FROM " + source + " WHERE NOT (" + check.expression() + ")";
    }

    @Override
    public String describeViolation(String collection) {
      return "Collection '" + collection + "' has a record that breaks the check " + check.expression() + ".";
    }
  }

  record Conversion(String field, Type type, String mismatch) implements RecordRequirement {

    @Override
    public String toQuery(String source, Dialect dialect) {
      return "SELECT 1 FROM " + source + " WHERE " + mismatch;
    }

    @Override
    public String describeViolation(String collection) {
      return "Collection '" + collection + "' has a record whose value for the field '" + field + "' does not fit the new"
          + " type '" + type + "'.";
    }

    @Override
    public boolean isEnforced() {
      return false;
    }
  }

  record Relation(ForeignKey key, Table target, boolean isTargetNew) implements RecordRequirement {

    @Override
    public String toQuery(String source, Dialect dialect) {
      String notNullCondition = String.join(" AND ", key.columns().stream().map(column -> "entity." + dialect.quote(column)
          + " IS NOT NULL").toList());
      String match = String.join(" AND ",
          IntStream.range(0, key.columns().size()).mapToObj(i -> toJoinCondition(key.columns().get(i),
              key.referencedColumns().get(i), dialect)).toList());
      return "SELECT 1 FROM " + source + " WHERE " + notNullCondition + (isTargetNew
          ? ""
          : " AND NOT EXISTS (SELECT 1 FROM " + dialect.quote(key.table()) + " other WHERE " + match + ")");
    }

    private String toJoinCondition(String column, String referencedColumn, Dialect dialect) {
      String collation = target.column(referencedColumn).flatMap(id -> id.collation(dialect.name())).map(
          name -> " COLLATE " + name).orElse("");
      return "other." + dialect.quote(referencedColumn) + " = entity." + dialect.quote(column) + collation;
    }

    @Override
    public String describeViolation(String collection) {
      return "Collection '" + collection + "' has a record whose '" + String.join("', '", key.columns()) + "' is the id of"
          + " no record.";
    }
  }
}
