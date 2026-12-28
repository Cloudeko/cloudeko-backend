package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.RenewTransactionTokenRequest;
import dev.cloudeko.backend.api.v1.TransactionToken;
import dev.cloudeko.backend.signin.internal.TransactionTokenService;
import io.vertx.core.Future;

class RenewTransactionTokenHandler extends UnaryHandler<RenewTransactionTokenRequest, TransactionToken> {

  private final TransactionTokenService transactionTokens;

  RenewTransactionTokenHandler(TransactionTokenService transactionTokens) {
    this.transactionTokens = transactionTokens;
  }

  @Override
  protected Future<TransactionToken> respond(RenewTransactionTokenRequest request) {
    return transactionTokens.renew(request.getToken());
  }
}
