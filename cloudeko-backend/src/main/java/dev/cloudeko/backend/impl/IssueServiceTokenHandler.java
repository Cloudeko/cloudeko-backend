package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.IssueServiceTokenRequest;
import dev.cloudeko.backend.api.v1.TransactionToken;
import dev.cloudeko.backend.signin.internal.TransactionTokenService;
import io.vertx.core.Future;

class IssueServiceTokenHandler extends UnaryHandler<IssueServiceTokenRequest, TransactionToken> {

  private final TransactionTokenService transactionTokens;

  IssueServiceTokenHandler(TransactionTokenService transactionTokens) {
    this.transactionTokens = transactionTokens;
  }

  @Override
  protected Future<TransactionToken> respond(IssueServiceTokenRequest request) {
    return transactionTokens.issueForService(getConnection().getService());
  }
}
