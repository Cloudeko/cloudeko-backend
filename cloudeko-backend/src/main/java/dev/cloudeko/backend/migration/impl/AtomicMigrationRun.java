package dev.cloudeko.backend.migration.impl;

import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.database.internal.StatementSequence;
import dev.cloudeko.backend.database.internal.TableScript;
import dev.cloudeko.backend.storage.internal.CollectionVersionBackend;
import dev.cloudeko.backend.storage.v1.CollectionVersionEntity;
import io.vertx.core.Future;
import io.vertx.sqlclient.SqlConnection;

class AtomicMigrationRun extends MigrationRun {
  private final SqlDatabase database;
  private final CollectionVersionBackend versions;

  AtomicMigrationRun(SqlConnection connection, CollectionVersionEntity version, TableScript script, SqlDatabase database,
      CollectionVersionBackend versions) {
    super(connection, version, script);
    this.database = database;
    this.versions = versions;
  }

  @Override
  Future<Void> start() {
    StatementSequence sequence = new StatementSequence(getConnection());
    Future<Void> work = versions.insert(version).compose(_ -> sequence.execute(getScript().before())).compose(_ -> database
        .withTransaction(getConnection(), this::executeStatements));
    return work.eventually(() -> sequence.execute(getScript().after()))
        .recover(failure -> versions.deleteVersion(version).transform(
            _ -> Future.failedFuture(failure)));
  }

  @Override
  Future<Void> resume() {
    return versions.deleteVersion(version);
  }

  private Future<Void> executeStatements() {
    int total = getScript().statements().size();
    Future<Void> work = Future.succeededFuture();
    for (int i = 0; i < total; i++) {
      int index = i;
      work = work.compose(_ -> executeStatement(index));
    }
    return work.compose(_ -> saveProgress(total));
  }
}
