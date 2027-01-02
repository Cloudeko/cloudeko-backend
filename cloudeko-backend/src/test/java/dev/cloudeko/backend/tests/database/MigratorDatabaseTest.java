package dev.cloudeko.backend.tests.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.protobuf.ByteString;
import dev.cloudeko.backend.database.impl.Migrator;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import dev.cloudeko.backend.storage.v1.EventEntity;
import dev.cloudeko.data.Database;
import dev.cloudeko.data.Table;
import dev.cloudeko.data.protobuf.ProtobufExtension;
import io.vertx.core.Future;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

public abstract class MigratorDatabaseTest extends DatabaseTest {

  private Database database() {
    return Database.builder(pool, sqlDatabase.createDriver()).extension(new ProtobufExtension()).build();
  }

  private void migrate() throws TimeoutException {
    new Migrator(vertx, pool, sqlDatabase).migrate().await(TIMEOUT);
  }

  private int countMigrations() throws TimeoutException {
    return pool.query("SELECT source, version FROM backend_migration").execute().await(TIMEOUT).size();
  }

  @Test
  void createsTheTablesOfTheServiceAndOfItsLibraries() throws TimeoutException {
    migrate();

    for (String table : List.of("iam_account", "iam_session", "backend_client_application", "backend_collection_version",
        "backend_flow", "backend_device_authorization")) {
      assertThat(pool.query("SELECT * FROM " + table).execute().await(TIMEOUT).size()).isZero();
    }
  }

  @Test
  void runsEachMigrationOnce() throws TimeoutException {
    migrate();
    migrate();

    assertThat(countMigrations()).isEqualTo(3);
  }

  @Test
  void runsEachMigrationOnceWhenTwoProcessesStartTogether() throws TimeoutException {
    Pool otherPool = sqlDatabase.createPool(vertx);
    pool.query("SELECT 1").execute().await(TIMEOUT);
    Future<Void> firstMigration = new Migrator(vertx, pool, sqlDatabase).migrate();
    Future<Void> secondMigration = new Migrator(vertx, otherPool, sqlDatabase).migrate();

    Future.join(firstMigration, secondMigration).eventually(otherPool::close).await(TIMEOUT);

    assertThat(countMigrations()).isEqualTo(3);
  }

  @Test
  void changesATableThatAnotherConnectionChanged() throws TimeoutException {
    pool.query("CREATE TABLE sites (id INTEGER, extra INTEGER)").execute().await(TIMEOUT);
    SqlConnection firstConnection = pool.getConnection().await(TIMEOUT);
    SqlConnection secondConnection = pool.getConnection().await(TIMEOUT);
    secondConnection.query("SELECT extra FROM sites").execute().await(TIMEOUT);

    sqlDatabase.withTransaction(firstConnection, () -> firstConnection.query("ALTER TABLE sites DROP COLUMN extra").execute()
        .mapEmpty()).await(TIMEOUT);
    sqlDatabase.withTransaction(secondConnection, () -> secondConnection.query("ALTER TABLE sites ADD extra INTEGER")
        .execute().mapEmpty()).await(TIMEOUT);

    assertThat(firstConnection.query("SELECT extra FROM sites").execute().await(TIMEOUT).size()).isZero();
    Future.join(firstConnection.close(), secondConnection.close()).await(TIMEOUT);
  }

  @Test
  void keepsTheRowsOfAnEarlierStart() throws TimeoutException {
    migrate();
    Table<ClientApplicationEntity> clients = database().table(ClientApplicationEntity.getDefaultInstance());
    clients.insert(ClientApplicationEntity.newBuilder().setId("grafana").setEtag("1").build()).await(TIMEOUT);

    migrate();

    assertThat(clients.find("grafana").await(TIMEOUT)).hasValueSatisfying(client -> assertThat(client.getEtag()).isEqualTo(
        "1"));
  }

  @Test
  void keepsTheListsOfAClientApplication() throws TimeoutException {
    migrate();
    Table<ClientApplicationEntity> clients = database().table(ClientApplicationEntity.getDefaultInstance());
    ClientApplicationEntity grafana = ClientApplicationEntity.newBuilder().setId("grafana").setEtag("1").addScopes("openid")
        .addScopes("email").build();

    clients.insert(List.of(grafana, ClientApplicationEntity.newBuilder().setId("empty").setEtag("1").build())).await(
        TIMEOUT);

    assertThat(clients.find("grafana").await(TIMEOUT).orElseThrow().getScopesList()).containsExactly("openid", "email");
    assertThat(clients.find("empty").await(TIMEOUT).orElseThrow().getScopesList()).isEmpty();
  }

  @Test
  void numbersTheEventsInTheirOrder() throws TimeoutException {
    migrate();
    Table<EventEntity> events = database().table(EventEntity.getDefaultInstance());
    EventEntity event = EventEntity.newBuilder().setService("alarm").setCollection("example.Alarm").setTriggerName("publish")
        .setRecordId("a1").setAfter(ByteString.copyFromUtf8("after")).build();

    EventEntity firstEvent = events.insert(event.toBuilder().setId("1").build()).await(TIMEOUT);
    EventEntity secondEvent = events.insert(event.toBuilder().setId("2").build()).await(TIMEOUT);

    assertThat(secondEvent.getSequence()).isGreaterThan(firstEvent.getSequence());
    assertThat(secondEvent.hasBefore()).isFalse();
    assertThat(secondEvent.getAfter().toStringUtf8()).isEqualTo("after");
  }
}
