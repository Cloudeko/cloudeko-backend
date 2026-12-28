package dev.cloudeko.backend.tests.access;

import com.google.crypto.tink.Aead;
import dev.cloudeko.backend.access.impl.IamServerImpl;
import dev.cloudeko.backend.access.impl.RootKeyFile;
import dev.cloudeko.backend.access.internal.IamServer;
import dev.cloudeko.backend.access.internal.KeyClient;
import dev.cloudeko.backend.database.impl.Migrator;
import dev.cloudeko.backend.tests.database.DatabaseTest;
import dev.cloudeko.iam.Argon2Options;
import dev.cloudeko.iam.AuthenticationOptions;
import dev.cloudeko.iam.IamOptions;
import dev.cloudeko.iam.KeyOptions;
import dev.cloudeko.iam.RelyingPartyOptions;
import java.nio.file.Path;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

public abstract class IamDatabaseTest extends DatabaseTest {

  @TempDir
  Path keyDirectory;

  protected Aead rootKey;
  protected IamServer iam;
  private String deployment;

  @BeforeEach
  void startIam() throws TimeoutException {
    new Migrator(vertx, pool, sqlDatabase).migrate().await(TIMEOUT);
    deployIam();
  }

  private void deployIam() throws TimeoutException {
    rootKey = new RootKeyFile(vertx, keyDirectory.resolve("root-key.json")).read().await(TIMEOUT);
    IamOptions options = new IamOptions().setKeyOptions(new KeyOptions().setRoot(rootKey)).setAuthenticationOptions(
        authenticationOptions());
    IamServerImpl server = new IamServerImpl(sqlDatabase, options);
    deployment = vertx.deployVerticle(server).await(TIMEOUT);
    iam = server;
  }

  protected void restartIam() throws TimeoutException {
    vertx.undeploy(deployment).await(TIMEOUT);
    deployIam();
  }

  protected AuthenticationOptions authenticationOptions() throws TimeoutException {
    return new AuthenticationOptions().setMacKey(KeyClient.SESSIONS).setEncryptionKey(KeyClient.FACTORS)
        .setAccessTokenKey(KeyClient.ACCESS_TOKENS).setIssuer("https://plant.example.com").setRelyingPartyOptions(
            new RelyingPartyOptions().setId("plant.example.com").setName("Plant").addOrigin(
                "https://plant.example.com"))
        .setArgon2Options(new Argon2Options().setMemory(1024).setIterations(1)
            .setParallelism(1));
  }
}
