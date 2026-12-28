package dev.cloudeko.backend.account.impl;

import dev.cloudeko.backend.access.internal.AccountClient;
import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.access.internal.IamServer;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.account.internal.Session;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.api.v1.Factor;
import dev.cloudeko.backend.api.v1.Method;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

public class AccountAdministrationImpl implements AccountAdministration {

  private final AccountClient client;
  private final ExchangeClient exchanges;
  private final AccountService accounts;
  private final SessionService sessions;

  public AccountAdministrationImpl(IamServer iam, AccountService accounts, SessionService sessions) {
    this.client = iam.getAccountClient();
    this.exchanges = iam.getExchangeClient();
    this.accounts = accounts;
    this.sessions = sessions;
  }

  @Override
  public Future<Void> create(String account, String password) {
    AccountName name = new AccountName(account);
    if (password.isEmpty()) {
      return client.create(name);
    }
    exchanges.checkPasswordLength(password);
    return client.create(name).compose(_ -> exchanges.setPassword(name, password));
  }

  @Override
  public Future<Void> delete(String account) {
    return sessions.endByAccount(account)
        .compose(_ -> client.delete(new AccountName(account)));
  }

  @Override
  public Future<Void> setPassword(String account, String password) {
    return accounts.get(account)
        .compose(_ -> exchanges.setPassword(new AccountName(account), password))
        .compose(_ -> sessions.endByAccount(account));
  }

  @Override
  public Future<Void> requireNewPassword(String account) {
    return accounts.get(account)
        .compose(_ -> client.expirePassword(new AccountName(account)))
        .compose(_ -> sessions.endByAccount(account));
  }

  @Override
  public Future<List<Session>> listSessions(String account) {
    return accounts.get(account).compose(_ -> sessions.listByAccount(account));
  }

  @Override
  public Future<Void> endSession(String account, String session) {
    return listSessions(account)
        .compose(accountSessions -> accountSessions.stream().anyMatch(accountSession -> accountSession.getId().equals(session))
            ? sessions.end(session)
            : Future.failedFuture(new StatusException(GrpcStatus.NOT_FOUND, "Account '" + account + "' has no session '"
                + session + "'.")));
  }

  @Override
  public Future<Void> endSessions(String account) {
    return accounts.get(account).compose(_ -> sessions.endByAccount(account));
  }

  @Override
  public Future<List<Factor>> listFactors(String account) {
    return accounts.get(account).compose(_ -> client.listFactors(new AccountName(account))).map(factors -> factors
        .stream().map(factor -> Factor.newBuilder()
            .setId(client.getFactorId(factor))
            .setAccount(account)
            .setMethod(toMethod(factor.getKind()))
            .setProvider(factor.getProvider())
            .build())
        .toList());
  }

  @Override
  public Future<Void> deleteFactor(String account, String factor) {
    return listFactors(account)
        .compose(factors -> factors.stream().anyMatch(accountFactor -> accountFactor.getId().equals(factor))
            ? client.deleteFactor(factor)
            : Future.failedFuture(new StatusException(GrpcStatus.NOT_FOUND, "Account '" + account + "' has no factor '"
                + factor + "'.")));
  }

  private Method toMethod(dev.cloudeko.iam.authentication.v1.Factor.Kind kind) {
    return switch (kind) {
      case PASSWORD -> Method.METHOD_PASSWORD;
      case TOTP -> Method.METHOD_TOTP;
      case PASSKEY -> Method.METHOD_PASSKEY;
      case RECOVERY_CODES -> Method.METHOD_RECOVERY_CODE;
      case PROVIDER -> Method.METHOD_PROVIDER;
      case KIND_UNSPECIFIED, UNRECOGNIZED -> Method.METHOD_UNSPECIFIED;
    };
  }
}
