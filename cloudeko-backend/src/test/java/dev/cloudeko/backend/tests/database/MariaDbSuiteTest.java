package dev.cloudeko.backend.tests.database;

import dev.cloudeko.backend.database.impl.MariaDatabase;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIf;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.mariadb.MariaDBContainer;

@EnabledIf("isDockerAvailable")
class MariaDbSuiteTest extends DatabaseSuite {

  private static final String PASSWORD = "Made-up-" + UUID.randomUUID();
  private static final String IMAGE = System.getProperty("cloudeko.backend.test.mariadb.image",
      "mariadb:11.8");
  private static final MariaDBContainer CONTAINER = new MariaDBContainer(IMAGE).withPassword(PASSWORD)
      .withCommand("--max-connections=500").withTmpFs(Map.of(
          "/var/lib/mysql", "rw"));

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
    return new ServerTestDatabase(CONTAINER, MariaDatabase::new, "mariadb", 3306, "test", "root", PASSWORD);
  }
}
