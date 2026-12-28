package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.storage.v1.FlowEntity;
import dev.cloudeko.iam.authentication.v1.Exchange;
import io.vertx.core.Future;
import java.util.List;

abstract class AccountFlow extends FlowDefinition {

  private final AccessTokenService accessTokens;
  private final Status firstStatus;

  AccountFlow(String name, FlowStore store, ExchangeClient exchanges, AccessTokenService accessTokens, Status firstStatus) {
    super(name, store, exchanges);
    this.accessTokens = accessTokens;
    this.firstStatus = firstStatus;
  }

  abstract List<Challenge> readFirstChallenges(Exchange exchange);

  @Override
  Future<AuthenticationFlow> start(String accessToken) {
    return accessTokens.getSessionByToken(accessToken)
        .compose(session -> exchanges.startWithSubject(getName(), new AccountName(session
            .getAccount())).compose(exchange -> createFlow(session.getAccount(), exchange)));
  }

  @Override
  Future<Boolean> isAllowed(Flow flow, String accessToken) {
    return accessTokens.getSessionByToken(accessToken).map(session -> session.getAccount().equals(flow.entity().getAccount()));
  }

  private Future<AuthenticationFlow> createFlow(String account, Exchange exchange) {
    FlowEntity request = FlowEntity.newBuilder()
        .setDefinition(getName())
        .setStatus(firstStatus.name())
        .setAccount(account)
        .setExchange(exchange.getName())
        .setExchangeRevision(exchange.getRevision())
        .build();
    return store.insert(request, readFirstChallenges(exchange)).compose(flow -> exchange.hasResult()
        ? complete(flow, exchange.getResult())
        : store.toMessage(flow));
  }
}
