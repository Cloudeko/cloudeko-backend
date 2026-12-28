package dev.cloudeko.backend.database.impl;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.internal.Violation;
import dev.cloudeko.data.Driver;
import dev.cloudeko.data.sqlserver.SqlServerDriver;
import dev.cloudeko.database.expression.Expression;
import dev.cloudeko.database.filter.Filter;
import dev.cloudeko.database.statement.StatementWriter;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.Namespace;
import dev.cloudeko.schema.Schema;
import dev.cloudeko.schema.Table;
import dev.cloudeko.schema.attribute.Index;
import dev.cloudeko.schema.sqlserver.SqlServerDialect;
import io.vertx.core.Future;
import io.vertx.core.json.JsonArray;
import io.vertx.mssqlclient.MSSQLException;
import io.vertx.sqlclient.DatabaseException;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

public class SqlServerDatabase extends ServerDatabase {
  public static final String SCHEME = "sqlserver";

  public SqlServerDatabase(DatabaseOptions options) {
    super(options, SCHEME, 1433);
  }

  @Override
  public Driver createDriver() {
    return new SqlServerDriver();
  }

  @Override
  public Dialect getDialect() {
    return new SqlServerDialect();
  }

  @Override
  public List<String> getLockStatements() {
    return List.of("DECLARE @status INT; EXEC @status = sp_getapplock @Resource = 'cloudeko_backend',"
        + " @LockMode = 'Exclusive', @LockOwner = 'Session', @LockTimeout = 60000;"
        + " IF @status < 0 THROW 50000, 'The lock of the migrations is taken.', 1");
  }

  @Override
  public List<String> getUnlockStatements() {
    return List.of("EXEC sp_releaseapplock @Resource = 'cloudeko_backend', @LockOwner = 'Session'");
  }

  @Override
  public String getMigrationTableStatement() {
    return "IF OBJECT_ID(N'backend_migration', N'U') IS NULL CREATE TABLE backend_migration"
        + " (source VARCHAR(20) NOT NULL, version VARCHAR(14) NOT NULL, PRIMARY KEY (source, version))";
  }

  @Override
  public Future<Void> withTransaction(SqlConnection connection, Supplier<Future<Void>> work) {
    return new TableTransaction(connection, "BEGIN TRANSACTION").execute(work);
  }

  @Override
  public Schema toDatabaseSchema(Schema tables) {
    return new Schema(tables.namespaces().stream().map(namespace -> new Namespace(namespace.name(), namespace.tables()
        .stream().map(this::toDatabaseTable).toList())).toList());
  }

  private Table toDatabaseTable(Table table) {
    return new Table(table.id(), table.name(), table.columns(), table.attributes().stream().map(
        attribute -> attribute instanceof Index index && index.unique() ? toDatabaseIndex(index, table) : attribute).toList());
  }

  private Index toDatabaseIndex(Index index, Table table) {
    List<String> notNullConditions = index.columns().stream().filter(name -> table.column(name).orElseThrow().nullable()).map(
        name -> getDialect().quote(name) + " IS NOT NULL").toList();
    List<String> conditions = Stream.concat(index.rows().map(Stream::of, Stream::<String> empty), notNullConditions.stream())
        .toList();
    return index.withWhere(String.join(" AND ", conditions));
  }

  @Override
  public Filter createInFilter(String column, List<String> values) {
    return values.isEmpty() ? super.createInFilter(column, values) : new JsonIn(column, values);
  }

  @Override
  Optional<Violation.Kind> findViolationKind(DatabaseException failure) {
    return Optional.ofNullable(switch (failure.getErrorCode()) {
      case 547 -> failure.getMessage().contains("CHECK constraint") ? Violation.Kind.CHECK : Violation.Kind.REFERENCE;
      case 515 -> Violation.Kind.REQUIRED;
      case 2628, 8152 -> Violation.Kind.LENGTH;
      case 220, 8115 -> Violation.Kind.RANGE;
      case 50000 -> Violation.Kind.RULE;
      case 1205, 3960 -> Violation.Kind.CONFLICT;
      default -> null;
    });
  }

  @Override
  String getRule(DatabaseException failure) {
    return failure instanceof MSSQLException sqlServer ? sqlServer.errorMessage() : failure.getMessage();
  }

  private record JsonIn(String column, List<String> values) implements Filter {
    @Override
    public void render(StatementWriter sql) {
      sql.append("(").render(Expression.column(column)).append(
          " IN (SELECT value COLLATE Latin1_General_100_BIN2 FROM OPENJSON(").param(new JsonArray(values).encode()).append(
              ")))");
    }
  }
}
