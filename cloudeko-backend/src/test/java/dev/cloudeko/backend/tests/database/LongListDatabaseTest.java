package dev.cloudeko.backend.tests.database;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.backend.database.impl.Migrator;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import dev.cloudeko.data.Database;
import dev.cloudeko.data.Table;
import dev.cloudeko.data.protobuf.ProtobufExtension;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class LongListDatabaseTest extends DatabaseTest {

  private Table<ClientApplicationEntity> createClients() throws TimeoutException {
    new Migrator(vertx, pool, sqlDatabase).migrate().await(TIMEOUT);
    Table<ClientApplicationEntity> clients = Database.builder(pool, sqlDatabase.createDriver())
        .extension(new ProtobufExtension())
        .build().table(ClientApplicationEntity.getDefaultInstance());
    clients.insert(List.of(ClientApplicationEntity.newBuilder().setId("client-1").setEtag("1").build(),
        ClientApplicationEntity.newBuilder().setId("other")
            .setEtag("1").build()))
        .await(TIMEOUT);
    return clients;
  }

  @ParameterizedTest
  @ValueSource(ints = { 2_000, 10_000 })
  void findsARowAmongManyIds(int count) throws TimeoutException {
    Table<ClientApplicationEntity> clients = createClients();
    List<String> ids = IntStream.rangeClosed(1, count).mapToObj(i -> "client-" + i).toList();

    List<ClientApplicationEntity> entities = clients.list(clients.query().where(sqlDatabase.createInFilter("id", ids)))
        .await(TIMEOUT);

    assertThat(entities).extracting(ClientApplicationEntity::getId).containsExactly("client-1");
  }

  @Test
  void tellsIdsApartByTheirCase() throws TimeoutException {
    Table<ClientApplicationEntity> clients = createClients();

    assertThat(clients.list(clients.query().where(sqlDatabase.createInFilter("id", List.of("Client-1", "OTHER"))))
        .await(TIMEOUT)).isEmpty();
  }

  @Test
  void findsNothingAmongNoIds() throws TimeoutException {
    Table<ClientApplicationEntity> clients = createClients();

    assertThat(clients.list(clients.query().where(sqlDatabase.createInFilter("id", List.of()))).await(TIMEOUT)).isEmpty();
  }
}
