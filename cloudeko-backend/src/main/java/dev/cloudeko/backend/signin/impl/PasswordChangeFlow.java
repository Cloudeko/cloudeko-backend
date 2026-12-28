package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.iam.authentication.v1.Exchange;
import dev.cloudeko.iam.authentication.v1.Result;
import io.vertx.core.Future;
import java.util.List;

class PasswordChangeFlow extends AccountFlow {
  private final SessionService sessions;

  PasswordChangeFlow(FlowStore store, ExchangeClient exchanges, AccessTokenService accessTokens,
      SessionService sessions) {
    super(ExchangeClient.CHANGE_PASSWORD, store, exchanges, accessTokens, Status.NEEDS_FIRST_FACTOR);
    this.sessions = sessions;
  }

  @Override
  List<Challenge> readFirstChallenges(Exchange exchange) {
    return new ExchangeStep(exchange).getChallenges().stream().filter(challenge -> FIRST_FACTORS.contains(challenge.getMethod())
        || challenge.getMethod() == Method.METHOD_PROVIDER).toList();
  }

  @Override
  Future<AuthenticationFlow> complete(Flow flow, Result result) {
    return sessions.endByAccount(flow.entity().getAccount()).compose(_ -> super.complete(flow, result));
  }
}
