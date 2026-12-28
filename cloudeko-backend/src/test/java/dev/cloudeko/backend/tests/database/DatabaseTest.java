package dev.cloudeko.backend.tests.database;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.tests.VertxTest;
import io.vertx.sqlclient.Pool;
import java.nio.file.Path;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

public abstract class DatabaseTest extends VertxTest {

  @TempDir
  protected Path dataDirectory;

  protected SqlDatabase sqlDatabase;
  private DatabaseOptions database;
  protected Pool pool;

  protected abstract TestDatabase testDatabase();

  @BeforeEach
  void createDatabase() throws TimeoutException {
    database = testDatabase().createDatabase(vertx);
    sqlDatabase = testDatabase().open(database, dataDirectory);
    pool = sqlDatabase.createPool(vertx);
  }

  @AfterEach
  void dropDatabase() throws TimeoutException {
    pool.close().await(TIMEOUT);
    testDatabase().dropDatabase(vertx, database);
  }
}
