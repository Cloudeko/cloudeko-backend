package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.AccountClient;
import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.iam.ExchangeContext;
import dev.cloudeko.iam.IamException;
import dev.cloudeko.iam.authentication.v1.Factor;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;

class SignInInterceptor implements Handler<ExchangeContext> {

  private final AccountService accounts;
  private final AccountClient client;

  SignInInterceptor(AccountService accounts, AccountClient client) {
    this.accounts = accounts;
    this.client = client;
  }

  @Override
  public void handle(ExchangeContext exchange) {
    if (!exchange.definition().startsWith(ExchangeClient.SIGN_IN)) {
      exchange.next();
      return;
    }
    checkSignIn(exchange.definition(), exchange.account().orElse("")).onSuccess(_ -> exchange.next()).onFailure(
        exchange::fail);
  }

  private Future<Void> checkSignIn(String definition, String accountName) {
    String id = accountName.substring(accountName.indexOf('/') + 1);
    return accounts.find(id).compose(account -> {
      if (account.isEmpty() || account.get().isDisabled()) {
        throw new IamException(GrpcStatus.FAILED_PRECONDITION, "The account '" + id + "' is disabled.");
      }
      return definition.endsWith(ExchangeClient.NEW_PASSWORD_SUFFIX)
          ? Future.succeededFuture(List.<Factor> of())
          : client.listFactors(new AccountName(id));
    }).compose(factors -> factors.stream().anyMatch(Factor::getExpired)
        ? Future.failedFuture(new IamException(GrpcStatus.FAILED_PRECONDITION, "The account '" + id
            + "' requires a new password."))
        : Future.succeededFuture());
  }
}
