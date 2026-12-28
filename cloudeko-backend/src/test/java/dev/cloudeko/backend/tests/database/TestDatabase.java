package dev.cloudeko.backend.tests.database;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import io.vertx.core.Vertx;
import java.nio.file.Path;
import java.util.concurrent.TimeoutException;

public interface TestDatabase {

  DatabaseOptions createDatabase(Vertx vertx) throws TimeoutException;

  SqlDatabase open(DatabaseOptions database, Path dataDirectory);

  void dropDatabase(Vertx vertx, DatabaseOptions database) throws TimeoutException;

  int countConnections(Vertx vertx, DatabaseOptions database) throws TimeoutException;
}
