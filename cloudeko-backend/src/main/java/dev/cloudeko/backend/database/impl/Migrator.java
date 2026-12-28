package dev.cloudeko.backend.database.impl;

import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.database.internal.StatementSequence;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.SqlConnection;
import io.vertx.sqlclient.SqlResult;
import java.util.List;
import java.util.Set;
import java.util.stream.Collector;
import java.util.stream.Collectors;

public class Migrator {

  static final List<Migration> MIGRATIONS = List.of(
      new Migration("openfga", "cloudeko/openfga/migration", "20261217081636"),
      new Migration("iam", "cloudeko/iam/migration", "20261217081818"),
      new Migration("iam", "cloudeko/iam/migration", "20261228082942"),
      new Migration("backend", "dev/cloudeko/backend/migrations", "20261228084115"));

  private final Vertx vertx;
  private final Pool pool;
  private final SqlDatabase database;

  public Migrator(Vertx vertx, Pool pool, SqlDatabase database) {
    this.vertx = vertx;
    this.pool = pool;
    this.database = database;
  }

  public Future<Void> migrate() {
    return pool.withConnection(connection -> {
      Future<Void> lock = new StatementSequence(connection).execute(database.getLockStatements());
      return lock.compose(
          _ -> executeMigrations(connection)
              .eventually(() -> new StatementSequence(connection).execute(database.getUnlockStatements())));
    });
  }

  private Future<Void> executeMigrations(SqlConnection connection) {
    Future<Void> migrations = new StatementSequence(connection).execute(List.of(database.getMigrationTableStatement()));
    for (Migration migration : MIGRATIONS) {
      migrations = migrations.compose(_ -> migrate(connection, migration));
    }
    return migrations;
  }

  private Future<Void> migrate(SqlConnection connection, Migration migration) {
    return database.withTransaction(connection, () -> listVersions(connection, migration.source()).compose(
        versions -> versions.contains(migration.version()) ? Future.succeededFuture()
            : executeMigration(connection, migration)));
  }

  private Future<Void> executeMigration(SqlConnection connection, Migration migration) {
    String insert = "INSERT INTO backend_migration (source, version) VALUES ('" + migration.source() + "', '"
        + migration.version() + "')";
    Future<List<String>> statements = vertx.executeBlocking(() -> migration.readStatements(database));
    Future<Void> script = statements.compose(scriptStatements -> new StatementSequence(connection).execute(scriptStatements));
    return script.compose(_ -> new StatementSequence(connection).execute(List.of(insert)));
  }

  private Future<Set<String>> listVersions(SqlConnection connection, String source) {
    Collector<Row, ?, Set<String>> versions = Collectors.mapping(row -> row.getString(0), Collectors.toSet());
    String select = "SELECT version FROM backend_migration WHERE source = '" + source + "'";
    return connection.query(select).collecting(versions).execute().map(SqlResult::value);
  }
}
