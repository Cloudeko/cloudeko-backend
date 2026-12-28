package dev.cloudeko.backend.database.impl;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.internal.Violation;
import dev.cloudeko.data.Driver;
import dev.cloudeko.data.postgres.PostgresDriver;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.postgres.PostgresDialect;
import io.vertx.core.Future;
import io.vertx.pgclient.PgException;
import io.vertx.sqlclient.DatabaseException;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

public class PostgresDatabase extends ServerDatabase {
  public static final String SCHEME = "postgresql";

  public PostgresDatabase(DatabaseOptions options) {
    super(options, SCHEME, 5432);
  }

  @Override
  public Driver createDriver() {
    return new PostgresDriver();
  }

  @Override
  public Dialect getDialect() {
    return new PostgresDialect();
  }

  @Override
  public List<String> getLockStatements() {
    return List.of("SELECT pg_advisory_lock(hashtext('cloudeko_backend'))");
  }

  @Override
  public List<String> getUnlockStatements() {
    return List.of("SELECT pg_advisory_unlock(hashtext('cloudeko_backend'))");
  }

  @Override
  public String getMigrationTableStatement() {
    return "CREATE TABLE IF NOT EXISTS backend_migration (source VARCHAR(20) NOT NULL, version VARCHAR(14) NOT NULL,"
        + " PRIMARY KEY (source, version))";
  }

  @Override
  public Future<Void> withTransaction(SqlConnection connection, Supplier<Future<Void>> work) {
    return new TableTransaction(connection, "BEGIN").execute(work);
  }

  @Override
  Optional<Violation.Kind> findViolationKind(DatabaseException failure) {
    return Optional.ofNullable(switch (String.valueOf(failure.getSqlState())) {
      case "23514" -> Violation.Kind.CHECK;
      case "23502" -> Violation.Kind.REQUIRED;
      case "22001" -> Violation.Kind.LENGTH;
      case "22003" -> Violation.Kind.RANGE;
      case "22021" -> Violation.Kind.TEXT;
      case "23503" -> Violation.Kind.REFERENCE;
      case "P0001" -> Violation.Kind.RULE;
      case "40001", "40P01" -> Violation.Kind.CONFLICT;
      default -> null;
    });
  }

  @Override
  String getRule(DatabaseException failure) {
    return failure instanceof PgException postgres ? postgres.getErrorMessage() : failure.getMessage();
  }
}
