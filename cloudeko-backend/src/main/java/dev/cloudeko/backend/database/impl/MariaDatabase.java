package dev.cloudeko.backend.database.impl;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.internal.Violation;
import dev.cloudeko.data.Driver;
import dev.cloudeko.data.mariadb.MariaDbDriver;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.mariadb.MariaDbDialect;
import dev.cloudeko.schema.protobuf.TableOptions;
import io.vertx.core.Future;
import io.vertx.sqlclient.DatabaseException;
import io.vertx.sqlclient.SqlConnectOptions;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

public class MariaDatabase extends ServerDatabase {
  public static final String SCHEME = "mariadb";

  public MariaDatabase(DatabaseOptions options) {
    super(options, SCHEME, 3306);
  }

  @Override
  SqlConnectOptions createConnectOptions() {
    return SqlConnectOptions.fromUri(getUrl() + (getUrl().contains("?") ? "&" : "?") + "useAffectedRows=true");
  }

  @Override
  public Driver createDriver() {
    return new MariaDbDriver();
  }

  @Override
  public Dialect getDialect() {
    return new MariaDbDialect();
  }

  @Override
  public List<String> getLockStatements() {
    return List.of("BEGIN NOT ATOMIC IF COALESCE(GET_LOCK('cloudeko_backend', 60), 0) <> 1 THEN SIGNAL SQLSTATE '45000'"
        + " SET MESSAGE_TEXT = 'The lock of the migrations is taken.'; END IF; END");
  }

  @Override
  public List<String> getUnlockStatements() {
    return List.of("DO RELEASE_LOCK('cloudeko_backend')");
  }

  @Override
  public String getMigrationTableStatement() {
    return "CREATE TABLE IF NOT EXISTS backend_migration (source VARCHAR(20) NOT NULL, version VARCHAR(14) NOT NULL,"
        + " PRIMARY KEY (source, version))";
  }

  @Override
  public boolean hasTransactionalTables() {
    return false;
  }

  @Override
  public Future<Void> withTransaction(SqlConnection connection, Supplier<Future<Void>> work) {
    return work.get();
  }

  @Override
  public TableOptions withNamespace(TableOptions table, String namespace) {
    return super.withNamespace(table, getDatabaseName() + "_" + namespace);
  }

  @Override
  Optional<Violation.Kind> findViolationKind(DatabaseException failure) {
    return Optional.ofNullable(switch (failure.getErrorCode()) {
      case 4025 -> Violation.Kind.CHECK;
      case 1048, 1364 -> Violation.Kind.REQUIRED;
      case 1406 -> Violation.Kind.LENGTH;
      case 1264 -> Violation.Kind.RANGE;
      case 1216, 1217, 1451, 1452 -> Violation.Kind.REFERENCE;
      case 1644 -> Violation.Kind.RULE;
      case 1020, 1205, 1213, 1305 -> Violation.Kind.CONFLICT;
      default -> null;
    });
  }

  @Override
  String getRule(DatabaseException failure) {
    return failure.getMessage();
  }
}
