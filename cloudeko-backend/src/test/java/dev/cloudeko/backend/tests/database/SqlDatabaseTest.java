package dev.cloudeko.backend.tests.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.impl.MariaDatabase;
import dev.cloudeko.backend.database.impl.PostgresDatabase;
import dev.cloudeko.backend.database.impl.SqlServerDatabase;
import dev.cloudeko.backend.database.impl.SqliteDatabase;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.database.internal.TableScript;
import dev.cloudeko.backend.database.internal.Violation;
import dev.cloudeko.schema.protobuf.TableOptions;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class SqlDatabaseTest {

  private static final Path DATA_DIRECTORY = Path.of("/data");
  private static final String PASSWORD = "made-up-secret";

  private static DatabaseOptions server(String url) {
    return new DatabaseOptions().setUrl(url).setUser("anne").setPassword(PASSWORD);
  }

  private static SqlDatabase createDatabase(String url) {
    return new SqliteDatabase(new DatabaseOptions().setUrl(url), DATA_DIRECTORY);
  }

  static List<Arguments> readsTheUrlOfAServer() {
    return List.of(
        Arguments.of(new PostgresDatabase(server("postgresql://db/backend")), "postgresql://db:5432/backend"),
        Arguments.of(new PostgresDatabase(server("POSTGRESQL://db:6543/backend?sslmode=require")),
            "postgresql://db:6543/backend?sslmode=require"),
        Arguments.of(new MariaDatabase(server("mariadb://db/backend")), "mariadb://db:3306/backend"),
        Arguments.of(new SqlServerDatabase(server("sqlserver://db/backend")), "sqlserver://db:1433/backend"));
  }

  static List<Arguments> placesTheTablesOfAServiceApart() {
    return List.of(
        Arguments.of(new PostgresDatabase(server("postgresql://db/backend")), "alarm", "project"),
        Arguments.of(new SqlServerDatabase(server("sqlserver://db/backend")), "alarm", "project"),
        Arguments.of(new MariaDatabase(server("mariadb://db/backend")), "backend_alarm", "project"),
        Arguments.of(createDatabase("sqlite:backend.db"), "", "alarm__project"));
  }

  private void assertInvalid(Throwable failure, String part) {
    assertThat(failure).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(part).hasMessageEndingWith(
        ".");
    assertThat(failure.getMessage()).doesNotContain(PASSWORD);
  }

  @ParameterizedTest
  @MethodSource
  void readsTheUrlOfAServer(SqlDatabase database, String url) {
    assertThat(database.getUrl()).isEqualTo(url).startsWith(database.getScheme() + ":");
  }

  @Test
  void putsAFileOfSqliteInTheDataFolder() {
    SqlDatabase database = createDatabase("sqlite:./files/../backend.db");

    assertThat(database.getUrl()).isEqualTo("sqlite:/data/backend.db");
  }

  @ParameterizedTest
  @ValueSource(strings = { "sqlite:", "sqlite:.", "sqlite:../backend.db", "sqlite:/etc/backend.db" })
  void refusesAFileOutsideTheDataFolder(String url) {
    Throwable failure = catchThrowable(
        () -> createDatabase(url));

    assertInvalid(failure, "'database.url'");
  }

  @Test
  void refusesAUserForSqlite() {
    assertInvalid(catchThrowable(() -> new SqliteDatabase(server("sqlite:backend.db"),
        DATA_DIRECTORY)), "'database.user'");
  }

  @ParameterizedTest
  @ValueSource(strings = { "postgresql://anne:made-up-secret@db/backend",
      "postgresql://db/backend?password=made-up-secret", "postgresql://db/backend?User=anne", "postgresql:///backend",
      "postgresql://db", "postgresql://db/", "postgresql://made up/backend" })
  void refusesTheUrl(String url) {
    assertInvalid(catchThrowable(() -> new PostgresDatabase(server(url))), "'database.url'");
  }

  @Test
  void refusesAServerWithoutAUser() {
    assertInvalid(catchThrowable(() -> new MariaDatabase(new DatabaseOptions().setUrl("mariadb://db/backend"))),
        "'database.user'");
  }

  @Test
  void showsNoPasswordInTheTextOfTheOptions() {
    DatabaseOptions options = new DatabaseOptions().setUrl("mariadb://db/backend").setPassword(PASSWORD);

    assertThat(options.toString()).contains("mariadb://db/backend").doesNotContain(PASSWORD);
  }

  @ParameterizedTest
  @MethodSource
  void placesTheTablesOfAServiceApart(SqlDatabase database, String schema, String name) {
    TableOptions table = database.withNamespace(TableOptions.newBuilder().setName("project").build(), "alarm");
    assertThat(table.getSchema()).isEqualTo(schema);
    assertThat(table.getName()).isEqualTo(name);
  }

  @Test
  void keepsTheForeignKeySwitchOfSqliteOutOfTheTransaction() {
    SqlDatabase database = createDatabase("sqlite:backend.db");
    TableScript script = database.toTableScript(List.of("PRAGMA foreign_keys = OFF", "DROP TABLE a",
        "PRAGMA foreign_keys = ON"));
    assertThat(script).isEqualTo(new TableScript(List.of("PRAGMA foreign_keys = OFF"), List.of("DROP TABLE a"), List.of(
        "PRAGMA foreign_keys = ON")));
    assertThat(database.toTableScript(List.of("DROP TABLE a"))).isEqualTo(new TableScript(List.of(), List.of("DROP TABLE a"),
        List.of()));
  }

  @Test
  void namesTheFieldWithoutAValue() {
    SqlDatabase database = createDatabase("sqlite:backend.db");
    SQLException failure = new SQLException("[SQLITE_CONSTRAINT_NOTNULL] A NOT NULL constraint failed (NOT NULL constraint"
        + " failed: alarm__project.name)");
    assertThat(database.findViolation(failure)).contains(new Violation(Violation.Kind.REQUIRED, "name"));
    assertThat(database.findViolation(new IllegalStateException("closed"))).isEmpty();
  }
}
