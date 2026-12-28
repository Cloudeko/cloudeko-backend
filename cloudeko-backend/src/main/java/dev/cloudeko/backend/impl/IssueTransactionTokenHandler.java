package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.IssueTransactionTokenRequest;
import dev.cloudeko.backend.api.v1.TransactionToken;
import dev.cloudeko.backend.signin.internal.TransactionTokenService;
import io.vertx.core.Future;

class IssueTransactionTokenHandler extends UnaryHandler<IssueTransactionTokenRequest, TransactionToken> {

  private final TransactionTokenService transactionTokens;

  IssueTransactionTokenHandler(TransactionTokenService transactionTokens) {
    this.transactionTokens = transactionTokens;
  }

  @Override
  protected Future<TransactionToken> respond(IssueTransactionTokenRequest request) {
    return transactionTokens.issue(request.getAccessToken(), request.getContext());
  }
}
