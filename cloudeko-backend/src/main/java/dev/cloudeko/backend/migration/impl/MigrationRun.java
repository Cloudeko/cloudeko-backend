package dev.cloudeko.backend.migration.impl;

import dev.cloudeko.backend.database.internal.TableScript;
import dev.cloudeko.backend.storage.v1.CollectionVersionEntity;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;
import java.util.function.Predicate;

abstract class MigrationRun {
  final CollectionVersionEntity version;
  private final SqlConnection connection;
  private final TableScript script;

  MigrationRun(SqlConnection connection, CollectionVersionEntity version, TableScript script) {
    this.connection = connection;
    this.version = version;
    this.script = script;
  }

  abstract Future<Void> start();

  abstract Future<Void> resume();

  TableScript getScript() {
    return script;
  }

  SqlConnection getConnection() {
    return connection;
  }

  Future<Void> executeStatement(int index) {
    return retryStatement(index, _ -> false);
  }

  Future<Void> retryStatement(int index, Predicate<Throwable> isApplied) {
    List<String> statements = script.statements();
    return connection.query(statements.get(index)).execute().<Void> mapEmpty().recover(failure -> isApplied.test(failure)
        ? Future.succeededFuture()
        : Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, "The change of the tables of '" + version
            .getService() + "' stopped at statement " + (index + 1) + " of " + statements.size() + ": "
            + failure
                .getMessage())));
  }

  Future<Void> saveProgress(int statementCount) {
    return connection
        .query("UPDATE backend_collection_version SET statement_count = " + statementCount + " WHERE service = '" + version
            .getService() + "' AND version = " + version.getVersion())
        .execute().mapEmpty();
  }
}
