package dev.cloudeko.backend.migration.impl;

import dev.cloudeko.backend.database.internal.TableScript;
import dev.cloudeko.backend.storage.internal.CollectionVersionBackend;
import dev.cloudeko.backend.storage.v1.CollectionVersionEntity;
import io.vertx.core.Future;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;
import java.util.Locale;

class ResumableMigrationRun extends MigrationRun {
  private static final List<String> APPLIED_MESSAGES = List.of("already exists", "duplicate column", "duplicate key name",
      "duplicate foreign key", "check that column/key exists", "check that it exists", "unknown table");

  private final CollectionVersionBackend versions;

  ResumableMigrationRun(SqlConnection connection, CollectionVersionEntity version, TableScript script,
      CollectionVersionBackend versions) {
    super(connection, version, script);
    this.versions = versions;
  }

  @Override
  Future<Void> start() {
    return versions.insert(version).compose(_ -> executeStatements(0));
  }

  @Override
  Future<Void> resume() {
    int index = version.getStatementCount();
    return retryStatement(index, this::isAlreadyApplied).compose(_ -> saveProgress(index + 1))
        .compose(_ -> executeStatements(index + 1));
  }

  private Future<Void> executeStatements(int first) {
    Future<Void> work = Future.succeededFuture();
    for (int i = first; i < getScript().statements().size(); i++) {
      int index = i;
      work = work.compose(_ -> executeStatement(index)).compose(_ -> saveProgress(index + 1));
    }
    return work;
  }

  private boolean isAlreadyApplied(Throwable failure) {
    String message = failure.getMessage().toLowerCase(Locale.ROOT);
    return APPLIED_MESSAGES.stream().anyMatch(message::contains);
  }
}
