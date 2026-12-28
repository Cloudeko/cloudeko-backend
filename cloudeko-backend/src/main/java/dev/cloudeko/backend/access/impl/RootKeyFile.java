package dev.cloudeko.backend.access.impl;

import com.google.crypto.tink.Aead;
import com.google.crypto.tink.InsecureSecretKeyAccess;
import com.google.crypto.tink.KeysetHandle;
import com.google.crypto.tink.RegistryConfiguration;
import com.google.crypto.tink.TinkJsonProtoKeysetFormat;
import com.google.crypto.tink.aead.AeadConfig;
import com.google.crypto.tink.aead.PredefinedAeadParameters;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.FileSystemException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;

public class RootKeyFile {

  private final Vertx vertx;
  private final Path file;

  public RootKeyFile(Vertx vertx, Path file) {
    this.vertx = vertx;
    this.file = file;
  }

  public Future<Aead> read() {
    return vertx.executeBlocking(() -> {
      AeadConfig.register();
      KeysetHandle keyset = Files.exists(file)
          ? TinkJsonProtoKeysetFormat.parseKeyset(Files.readString(file), InsecureSecretKeyAccess.get())
          : create();
      return keyset.getPrimitive(RegistryConfiguration.get(), Aead.class);
    }).recover(failure -> Future.failedFuture(new FileSystemException("Root key file '" + file
        + "' cannot be read or written: " + failure.getMessage(), failure)));
  }

  private KeysetHandle create() throws GeneralSecurityException, IOException {
    KeysetHandle keyset = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM);
    Files.writeString(file, TinkJsonProtoKeysetFormat.serializeKeyset(keyset, InsecureSecretKeyAccess.get()),
        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    return keyset;
  }
}
