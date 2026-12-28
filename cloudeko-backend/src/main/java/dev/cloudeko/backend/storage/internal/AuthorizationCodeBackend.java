package dev.cloudeko.backend.storage.internal;

import com.google.protobuf.ByteString;
import dev.cloudeko.backend.storage.v1.AuthorizationCodeEntity;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Database;

public record AuthorizationCodeBackend(Database database) implements Backend<AuthorizationCodeEntity, ByteString> {

  @Override
  public AuthorizationCodeEntity prototype() {
    return AuthorizationCodeEntity.getDefaultInstance();
  }
}
