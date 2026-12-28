package dev.cloudeko.backend.storage.internal;

import dev.cloudeko.backend.storage.v1.ClientSecretEntity;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Database;

public record ClientSecretBackend(Database database) implements Backend<ClientSecretEntity, String> {

  @Override
  public ClientSecretEntity prototype() {
    return ClientSecretEntity.getDefaultInstance();
  }
}
