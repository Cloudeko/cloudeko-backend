package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.iam.authentication.v1.Exchange;
import java.util.List;

class PasswordChangeFlow extends AccountFlow {
  PasswordChangeFlow(FlowStore store, ExchangeClient exchanges, AccessTokenService accessTokens) {
    super(ExchangeClient.CHANGE_PASSWORD, store, exchanges, accessTokens, Status.NEEDS_FIRST_FACTOR);
  }

  @Override
  List<Challenge> readFirstChallenges(Exchange exchange) {
    return new ExchangeStep(exchange).getChallenges().stream().filter(challenge -> FIRST_FACTORS.contains(challenge.getMethod())
        || challenge.getMethod() == Method.METHOD_PROVIDER).toList();
  }
}
