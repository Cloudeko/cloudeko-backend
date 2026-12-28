package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.iam.authentication.v1.Exchange;
import dev.cloudeko.iam.authentication.v1.RecoveryCodes;
import dev.cloudeko.iam.authentication.v1.Result;
import io.vertx.core.Future;
import java.util.List;

class FactorFlow extends AccountFlow {

  FactorFlow(String name, FlowStore store, ExchangeClient exchanges, AccessTokenService accessTokens) {
    super(name, store, exchanges, accessTokens, Status.NEEDS_NEW_FACTOR);
  }

  @Override
  List<Challenge> readFirstChallenges(Exchange exchange) {
    return new ExchangeStep(exchange).getChallenges();
  }

  @Override
  Future<AuthenticationFlow> complete(Flow flow, Result result) {
    List<String> codes = findCredential(result, RecoveryCodes.getDefaultInstance()).map(message -> List.copyOf(message
        .getCodesList())).orElse(List.of());
    return super.complete(flow, result).map(step -> step.toBuilder().addAllRecoveryCodes(codes).build());
  }
}
