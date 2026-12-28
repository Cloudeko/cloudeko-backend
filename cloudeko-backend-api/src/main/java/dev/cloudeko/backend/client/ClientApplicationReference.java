package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccountServiceGrpcClient;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.RenewClientSecretRequest;
import dev.cloudeko.backend.api.v1.RenewClientSecretResponse;
import io.vertx.core.Future;

public class ClientApplicationReference extends RecordReference<ClientApplication> {

  ClientApplicationReference(Backend backend, String id) {
    super(backend.clientApplications(), id);
  }

  /**
   * Creates a new client secret, which replaces the previous one. Store the secret, because the backend cannot return it
   * again.
   *
   * @return a future that completes with the new secret
   */
  public Future<String> renewSecret() {
    return backend.send(AccountServiceGrpcClient.RenewClientSecret, RenewClientSecretRequest.newBuilder().setClient(
        getId()).build()).map(RenewClientSecretResponse::getSecret);
  }
}
