package dev.cloudeko.backend.tests.database;

import dev.cloudeko.backend.database.impl.SqlServerDatabase;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIf;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.mssqlserver.MSSQLServerContainer;

@EnabledIf("isDockerAvailable")
class SqlServerSuiteTest extends DatabaseSuite {

  private static final String PASSWORD = "Made-up-" + UUID.randomUUID();
  private static final String IMAGE = System.getProperty("cloudeko.backend.test.sqlserver.image",
      "mcr.microsoft.com/mssql/server:2022-latest");
  private static final MSSQLServerContainer CONTAINER = new MSSQLServerContainer(IMAGE).acceptLicense().withPassword(PASSWORD)
      .withTmpFs(Map.of("/var/opt/mssql", "rw,uid=10001,gid=0,mode=770"));

  static boolean isDockerAvailable() {
    return DockerClientFactory.instance().isDockerAvailable();
  }

  @BeforeAll
  static void startDatabase() {
    CONTAINER.start();
  }

  @AfterAll
  static void stopDatabase() {
    CONTAINER.stop();
  }

  @Override
  protected TestDatabase testDatabase() {
    return new ServerTestDatabase(CONTAINER, SqlServerDatabase::new, "sqlserver", 1433, "master", "sa", PASSWORD);
  }
}
