package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AccountServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Factor;
import dev.cloudeko.backend.api.v1.ListFactorsRequest;
import dev.cloudeko.backend.api.v1.ListFactorsResponse;
import io.vertx.core.Future;
import java.util.List;

public class FactorCollection {

  private final Backend backend;
  private final String account;

  FactorCollection(Backend backend, String account) {
    this.backend = backend;
    this.account = account;
  }

  /**
   * Lists the factors of the account, such as its authenticator app and its passkeys.
   *
   * @return a future that completes with the factors
   */
  public Future<List<Factor>> list() {
    return backend.send(AccountServiceGrpcClient.ListFactors, ListFactorsRequest.newBuilder().setAccount(account).build())
        .map(ListFactorsResponse::getFactorsList);
  }
}
