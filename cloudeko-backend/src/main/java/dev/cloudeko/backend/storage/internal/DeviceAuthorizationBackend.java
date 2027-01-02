package dev.cloudeko.backend.storage.internal;

import com.google.protobuf.ByteString;
import dev.cloudeko.backend.storage.v1.DeviceAuthorizationEntity;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Database;

public record DeviceAuthorizationBackend(Database database) implements Backend<DeviceAuthorizationEntity, ByteString> {

  @Override
  public DeviceAuthorizationEntity prototype() {
    return DeviceAuthorizationEntity.getDefaultInstance();
  }
}
