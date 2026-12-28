package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.account.internal.Account;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.Delivery;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.storage.v1.FlowEntity;
import dev.cloudeko.iam.authentication.v1.Result;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

class PasswordRecoveryFlow extends FlowDefinition {
  private final AccountService accounts;
  private final SessionService sessions;

  PasswordRecoveryFlow(FlowStore store, ExchangeClient exchanges, AccountService accounts,
      SessionService sessions) {
    super("recover-password", store, exchanges);
    this.accounts = accounts;
    this.sessions = sessions;
  }

  @Override
  Future<AuthenticationFlow> start(String accessToken) {
    FlowEntity request = FlowEntity.newBuilder().setDefinition(getName()).setStatus(Status.NEEDS_FIRST_FACTOR.name()).build();
    return store.insert(request, List.of(Challenge.newBuilder().setMethod(Method.METHOD_CODE).build()))
        .compose(store::toMessage);
  }

  @Override
  Future<AuthenticationFlow> continueFlow(Flow flow, ContinueFlowRequest request) {
    if (!request.hasSendCode()) {
      return super.continueFlow(flow, request);
    }
    flow.checkStatus(Status.NEEDS_FIRST_FACTOR);
    return accounts.findByIdentifier(request.getSendCode().getIdentifier()).compose(account -> account.isPresent() && !account
        .get().email().isEmpty()
            ? createCode(flow, account.get())
            : store.save(flow.toNextStep(flow.entity().toBuilder().clearExchange().build(), flow.challenges())));
  }

  @Override
  void checkExchange(Flow flow) {
    if (flow.entity().getExchange().isEmpty()) {
      throw new StatusException(GrpcStatus.PERMISSION_DENIED, "The credentials are wrong.");
    }
  }

  @Override
  Future<AuthenticationFlow> complete(Flow flow, Result result) {
    return sessions.endByAccount(AccountName.create(result.getAccount()).id()).compose(_ -> super.complete(flow, result));
  }

  private Future<AuthenticationFlow> createCode(Flow flow, Account account) {
    return exchanges.startRecovery(new AccountName(account.id())).compose(exchange -> {
      List<Challenge> codes = new ExchangeStep(exchange).getChallenges().stream().filter(challenge -> challenge
          .getMethod() == Method.METHOD_CODE).toList();
      List<Delivery> deliveries = exchange.getDeliveriesList().stream().map(delivery -> Delivery.newBuilder()
          .setRecipient(account.email())
          .setCode(delivery.getCode())
          .setExpireTime(delivery.getExpireTime())
          .build()).toList();
      return save(flow, exchange, Status.NEEDS_FIRST_FACTOR, codes).map(step -> step.toBuilder().addAllDeliveries(
          deliveries).build());
    });
  }
}
