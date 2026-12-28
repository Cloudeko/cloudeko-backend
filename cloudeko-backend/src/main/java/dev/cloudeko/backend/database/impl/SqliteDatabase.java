package dev.cloudeko.backend.database.impl;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.database.internal.TableScript;
import dev.cloudeko.backend.database.internal.Violation;
import dev.cloudeko.data.Driver;
import dev.cloudeko.data.sqlite.SqliteDriver;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.TableOptions;
import dev.cloudeko.schema.sqlite.SqliteDialect;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.jdbcclient.JDBCConnectOptions;
import io.vertx.jdbcclient.JDBCPool;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.PoolOptions;
import io.vertx.sqlclient.SqlConnection;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class SqliteDatabase implements SqlDatabase {
  public static final String SCHEME = "sqlite";
  private static final String ATTRIBUTES = "foreign_keys=on&journal_mode=wal&busy_timeout=60000";
  /**
   * Updates the tables that SQLite caches for each connection. A transaction that starts with a change of a table does not
   * see what another connection changed before.
   */
  private static final String REFRESH_TABLES = "SELECT 1 FROM sqlite_schema LIMIT 1";
  private static final String FOREIGN_KEYS_OFF = "PRAGMA foreign_keys = OFF";
  private static final String FOREIGN_KEYS_ON = "PRAGMA foreign_keys = ON";
  private static final Pattern RULE = Pattern.compile("SQL statement to abort \\((.*)\\)$", Pattern.DOTALL);
  private static final Pattern COLUMN = Pattern.compile("failed: \\w+\\.(\\w+)");

  private final String url;

  public SqliteDatabase(DatabaseOptions options, Path dataDirectory) {
    if (options.getUser() != null || options.getPassword() != null) {
      throw new IllegalArgumentException("Fields 'database.user' and 'database.password' must not be set for SQLite.");
    }
    String path = options.getUrl().substring(SCHEME.length() + 1);
    Path file = dataDirectory.resolve(path).normalize();
    if (path.isEmpty() || !file.startsWith(dataDirectory) || file.equals(dataDirectory)) {
      throw new IllegalArgumentException("Field 'database.url' must name a file in the data folder, as"
          + " 'sqlite:<PATH>'.");
    }
    this.url = SCHEME + ":" + file;
  }

  @Override
  public String getScheme() {
    return SCHEME;
  }

  @Override
  public String getUrl() {
    return url;
  }

  @Override
  public Pool createPool(Vertx vertx) {
    String attributes = (url.contains("?") ? "&" : "?") + ATTRIBUTES;
    return JDBCPool.pool(vertx, new JDBCConnectOptions().setJdbcUrl("jdbc:" + url + attributes), new PoolOptions()
        .setMaxSize(MAX_POOL_SIZE));
  }

  @Override
  public Driver createDriver() {
    return new SqliteDriver();
  }

  @Override
  public Dialect getDialect() {
    return new SqliteDialect();
  }

  @Override
  public List<String> getLockStatements() {
    return List.of();
  }

  @Override
  public List<String> getUnlockStatements() {
    return List.of();
  }

  @Override
  public String getMigrationTableStatement() {
    return "CREATE TABLE IF NOT EXISTS backend_migration (source TEXT NOT NULL, version TEXT NOT NULL,"
        + " PRIMARY KEY (source, version))";
  }

  @Override
  public boolean hasTransactionalTables() {
    return true;
  }

  @Override
  public Future<Void> withTransaction(SqlConnection connection, Supplier<Future<Void>> work) {
    return new TableTransaction(connection, "BEGIN IMMEDIATE").execute(() -> connection.query(REFRESH_TABLES).execute()
        .compose(_ -> work.get()));
  }

  @Override
  public TableScript toTableScript(List<String> statements) {
    if (!statements.contains(FOREIGN_KEYS_OFF)) {
      return SqlDatabase.super.toTableScript(statements);
    }
    List<String> transactionStatements = statements.stream()
        .filter(statement -> !statement.equals(FOREIGN_KEYS_OFF) && !statement
            .equals(FOREIGN_KEYS_ON))
        .toList();
    return new TableScript(List.of(FOREIGN_KEYS_OFF), transactionStatements, List.of(FOREIGN_KEYS_ON));
  }

  @Override
  public TableOptions withNamespace(TableOptions table, String namespace) {
    String prefix = namespace + "__";
    TableOptions.Builder copy = table.toBuilder().setName(prefix + table.getName());
    copy.getIndexBuilderList().stream().filter(index -> !index.getName().isEmpty()).forEach(index -> index.setName(
        prefix + index.getName()));
    return copy.build();
  }

  @Override
  public Optional<Violation> findViolation(Throwable failure) {
    if (!(failure instanceof SQLException)) {
      return Optional.empty();
    }
    String message = String.valueOf(failure.getMessage());
    return Stream.of(
        new SqliteError("SQLITE_CONSTRAINT_CHECK", Violation.Kind.CHECK),
        new SqliteError("SQLITE_CONSTRAINT_NOTNULL", Violation.Kind.REQUIRED),
        new SqliteError("SQLITE_CONSTRAINT_FOREIGNKEY", Violation.Kind.REFERENCE),
        new SqliteError("SQLITE_CONSTRAINT_TRIGGER", Violation.Kind.RULE),
        new SqliteError("SQLITE_BUSY", Violation.Kind.CONFLICT)).filter(error -> message.contains(error.code())).map(
            error -> new Violation(error.kind(), switch (error.kind()) {
              case REQUIRED -> findGroup(COLUMN, message).orElse("");
              case RULE -> findGroup(RULE, message).orElse(message);
              default -> "";
            }))
        .findFirst();
  }

  private Optional<String> findGroup(Pattern pattern, String message) {
    Matcher matcher = pattern.matcher(message);
    return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
  }

  private record SqliteError(String code, Violation.Kind kind) {
  }
}
