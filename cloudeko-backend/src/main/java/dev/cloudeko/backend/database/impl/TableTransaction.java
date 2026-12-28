package dev.cloudeko.backend.database.impl;

import io.vertx.core.Future;
import io.vertx.sqlclient.SqlConnection;
import java.util.function.Supplier;

record TableTransaction(SqlConnection connection, String begin) {
  Future<Void> execute(Supplier<Future<Void>> work) {
    Future<Void> commit = executeStatement(begin).compose(_ -> work.get()).compose(_ -> executeStatement("COMMIT"));
    return commit.recover(failure -> executeStatement("ROLLBACK").transform(_ -> Future.failedFuture(failure)));
  }

  private Future<Void> executeStatement(String statement) {
    return connection.query(statement).execute().mapEmpty();
  }
}
