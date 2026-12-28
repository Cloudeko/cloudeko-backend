package dev.cloudeko.backend.tests.database;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.impl.SqliteDatabase;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import io.vertx.core.Vertx;
import java.nio.file.Path;
import java.util.concurrent.TimeoutException;

public class SqliteTestDatabase implements TestDatabase {

  @Override
  public DatabaseOptions createDatabase(Vertx vertx) throws TimeoutException {
    return new DatabaseOptions().setUrl("sqlite:backend.db");
  }

  @Override
  public SqlDatabase open(DatabaseOptions database, Path dataDirectory) {
    return new SqliteDatabase(database, dataDirectory);
  }

  @Override
  public void dropDatabase(Vertx vertx, DatabaseOptions database) {
  }

  @Override
  public int countConnections(Vertx vertx, DatabaseOptions database) {
    return 0;
  }
}
