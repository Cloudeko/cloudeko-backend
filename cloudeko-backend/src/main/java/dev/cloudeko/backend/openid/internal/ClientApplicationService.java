package dev.cloudeko.backend.openid.internal;

import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.AuthenticationProvider;
import io.vertx.ext.auth.authentication.Credentials;
import java.util.List;
import java.util.Optional;

public interface ClientApplicationService extends AuthenticationProvider {

  List<String> SCOPES = List.of("openid", "profile", "email");

  /**
   * Finds a client application by its id.
   */
  Future<Optional<ClientApplicationEntity>> find(String id);

  /**
   * Creates a new secret for a client application and returns it. The previous secret is then not valid anymore. It
   * fails with {@code FAILED_PRECONDITION} when the client application is public, because it has no secret.
   */
  Future<String> renewSecret(String id);

  /**
   * Checks the id and the secret of a client application, which are the username and the password of the credentials.
   * The password must be empty for a public client application.
   */
  @Override
  Future<User> authenticate(Credentials credentials);
}
