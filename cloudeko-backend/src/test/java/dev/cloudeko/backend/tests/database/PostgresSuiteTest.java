package dev.cloudeko.backend.tests.database;

import dev.cloudeko.backend.database.impl.PostgresDatabase;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIf;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

@EnabledIf("isDockerAvailable")
class PostgresSuiteTest extends DatabaseSuite {

  private static final String PASSWORD = "Made-up-" + UUID.randomUUID();
  private static final String IMAGE = System.getProperty("cloudeko.backend.test.postgres.image",
      "postgres:17-alpine");
  private static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer(IMAGE).withPassword(PASSWORD)
      .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=500");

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
    return new ServerTestDatabase(CONTAINER, PostgresDatabase::new, "postgresql", 5432, "postgres", "test", PASSWORD);
  }
}
