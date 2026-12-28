package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.OAuth2Error;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.storage.internal.ClientApplicationBackend;
import dev.cloudeko.backend.storage.internal.ClientSecretBackend;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import dev.cloudeko.backend.storage.v1.ClientSecretEntity;
import dev.cloudeko.data.Database;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.CredentialValidationException;
import io.vertx.ext.auth.authentication.Credentials;
import io.vertx.ext.auth.authentication.UsernamePasswordCredentials;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.security.MessageDigest;
import java.util.Optional;

public class ClientApplicationServiceImpl implements ClientApplicationService {

  private final Database database;
  private final ClientApplicationBackend clients;
  private final ClientSecretBackend secrets;

  public ClientApplicationServiceImpl(Database database) {
    this.database = database;
    this.clients = new ClientApplicationBackend(database);
    this.secrets = new ClientSecretBackend(database);
  }

  @Override
  public Future<Optional<ClientApplicationEntity>> find(String id) {
    return clients.findById(id);
  }

  @Override
  public Future<User> authenticate(Credentials credentials) {
    return credentials instanceof UsernamePasswordCredentials client
        ? isSecretValid(client.getUsername(), client.getPassword()).map(isAuthentic -> {
          if (!isAuthentic) {
            throw new OAuthException(OAuth2Error.INVALID_CLIENT.setDescription("The client ID or the secret is wrong."));
          }
          return User.fromName(client.getUsername());
        })
        : Future.failedFuture(new CredentialValidationException("The credentials are not a client ID and a secret."));
  }

  @Override
  public Future<String> renewSecret(String id) {
    Secret secret = Secret.create();
    ClientSecretEntity entity = ClientSecretEntity.newBuilder().setClientApplication(id).setSecretHash(secret.hash()).build();
    return database.transaction(_ -> find(id).compose(application -> {
      ClientApplicationEntity client = application.orElseThrow(() -> new StatusException(GrpcStatus.NOT_FOUND,
          "Client application '" + id + "' does not exist."));
      if (client.getPublic()) {
        throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Client application '" + id
            + "' is public, so it has no secret.");
      }
      return secrets.deleteById(id).compose(_ -> secrets.insert(entity));
    })).map(secret.value());
  }

  private Future<Boolean> isSecretValid(String id, String secret) {
    return find(id).compose(application -> {
      if (application.isEmpty() || application.get().getPublic()) {
        return Future.succeededFuture(application.isPresent() && secret.isEmpty());
      }
      return secrets.findById(id).map(entity -> entity.isPresent() && MessageDigest.isEqual(new Secret(secret).hash()
          .toByteArray(), entity.get().getSecretHash().toByteArray()));
    });
  }
}
