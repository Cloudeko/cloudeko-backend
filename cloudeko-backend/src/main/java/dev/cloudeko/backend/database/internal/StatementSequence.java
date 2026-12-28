package dev.cloudeko.backend.database.internal;

import io.vertx.core.Future;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;

public record StatementSequence(SqlConnection connection) {

  public Future<Void> execute(List<String> statements) {
    Future<Void> execution = Future.succeededFuture();
    for (String statement : statements) {
      execution = execution.compose(_ -> connection.query(statement).execute().mapEmpty());
    }
    return execution;
  }
}
