package dev.cloudeko.backend.tests.database;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import io.vertx.core.Vertx;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.RowSet;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import org.testcontainers.containers.GenericContainer;

public class ServerTestDatabase implements TestDatabase {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private final GenericContainer<?> container;
  private final Function<DatabaseOptions, SqlDatabase> driver;
  private final String scheme;
  private final int port;
  private final String firstDatabase;
  private final String user;
  private final String password;

  public ServerTestDatabase(GenericContainer<?> container, Function<DatabaseOptions, SqlDatabase> driver,
      String scheme, int port, String firstDatabase, String user,
      String password) {
    this.container = container;
    this.driver = driver;
    this.scheme = scheme;
    this.port = port;
    this.firstDatabase = firstDatabase;
    this.user = user;
    this.password = password;
  }

  @Override
  public DatabaseOptions createDatabase(Vertx vertx) throws TimeoutException {
    String name = "test_" + UUID.randomUUID().toString().substring(0, 13).replace('-', '_');
    synchronized (container) {
      run(vertx, "CREATE DATABASE " + name);
    }
    return createOptions(name);
  }

  @Override
  public SqlDatabase open(DatabaseOptions database, Path dataDirectory) {
    return driver.apply(database);
  }

  @Override
  public void dropDatabase(Vertx vertx, DatabaseOptions database) throws TimeoutException {
    String name = getName(database);
    switch (scheme) {
      case "postgresql" -> run(vertx, "DROP DATABASE " + name + " WITH (FORCE)");
      case "mariadb" -> {
        for (Row row : run(vertx, "SELECT schema_name FROM information_schema.schemata WHERE schema_name LIKE '" + name
            + "%'")) {
          run(vertx, "DROP DATABASE `" + row.getString(0) + "`");
        }
      }
      default -> run(vertx, "ALTER DATABASE " + name + " SET SINGLE_USER WITH ROLLBACK IMMEDIATE; DROP DATABASE "
          + name);
    }
  }

  @Override
  public int countConnections(Vertx vertx, DatabaseOptions database) throws TimeoutException {
    String name = getName(database);
    String query = switch (scheme) {
      case "postgresql" -> "SELECT count(*) FROM pg_stat_activity WHERE datname = '" + name + "'";
      case "mariadb" -> "SELECT count(*) FROM information_schema.processlist WHERE db = '" + name + "'";
      default -> "SELECT count(*) FROM sys.dm_exec_sessions WHERE database_id = DB_ID('" + name + "')";
    };
    return run(vertx, query).iterator().next().getInteger(0);
  }

  private RowSet<Row> run(Vertx vertx, String sql) throws TimeoutException {
    Pool pool = driver.apply(createOptions(firstDatabase)).createPool(vertx);
    return pool.query(sql).execute().eventually(pool::close).await(TIMEOUT);
  }

  private String getName(DatabaseOptions database) {
    return database.getUrl().substring(database.getUrl().lastIndexOf('/') + 1);
  }

  private DatabaseOptions createOptions(String database) {
    String url = scheme + "://" + container.getHost() + ":" + container.getMappedPort(port) + "/" + database;
    return new DatabaseOptions().setUrl(url).setUser(user).setPassword(password);
  }
}
