package dev.cloudeko.backend.storage.internal;

import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Database;

public record ClientApplicationBackend(Database database) implements Backend<ClientApplicationEntity, String> {

  @Override
  public ClientApplicationEntity prototype() {
    return ClientApplicationEntity.getDefaultInstance();
  }
}
