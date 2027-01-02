package dev.cloudeko.backend.signin.impl;

import com.google.protobuf.Any;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.iam.authentication.v1.Exchange;
import dev.cloudeko.iam.authentication.v1.Result;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

abstract class FlowDefinition {

  static final Set<Method> FIRST_FACTORS = Set.of(Method.METHOD_PASSWORD, Method.METHOD_PASSKEY);
  private static final Set<Method> SECOND_FACTORS = Set.of(Method.METHOD_PASSWORD, Method.METHOD_PASSKEY,
      Method.METHOD_TOTP, Method.METHOD_RECOVERY_CODE);

  final FlowStore store;
  final ExchangeClient exchanges;
  private final String name;

  FlowDefinition(String name, FlowStore store, ExchangeClient exchanges) {
    this.name = name;
    this.store = store;
    this.exchanges = exchanges;
  }

  String getName() {
    return name;
  }

  abstract Future<AuthenticationFlow> start(String accessToken);

  Future<Boolean> isAllowed(Flow flow, String accessToken) {
    return Future.succeededFuture(true);
  }

  Future<AuthenticationFlow> continueFlow(Flow flow, ContinueFlowRequest request) {
    ChallengeAnswer answer = ChallengeAnswer.create(request);
    if (request.hasNewPassword()) {
      flow.checkStatus(Status.NEEDS_NEW_PASSWORD);
      exchanges.checkPasswordLength(request.getNewPassword().getPassword());
    }
    flow.checkMethod(answer.method());
    checkExchange(flow);
    return exchanges.continueExchange(flow.entity().getExchange(), flow.entity().getExchangeRevision(), answer.message(),
        request.getDevice())
        .compose(
            exchange -> saveNextStep(flow, exchange));
  }

  void checkExchange(Flow flow) {
    if (flow.entity().getExchange().isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "The flow requires a username or an email address"
          + " first.");
    }
  }

  Future<AuthenticationFlow> saveNextStep(Flow flow, Exchange exchange) {
    if (exchange.hasResult()) {
      return complete(flow, exchange.getResult());
    }
    List<Challenge> next = new ExchangeStep(exchange).getChallenges();
    boolean needsNewPassword = next.size() == 1 && next.getFirst().getMethod() == Method.METHOD_PASSWORD;
    return needsNewPassword
        ? save(flow, exchange, Status.NEEDS_NEW_PASSWORD, next)
        : save(flow, exchange, Status.NEEDS_SECOND_FACTOR, next.stream().filter(challenge -> SECOND_FACTORS.contains(
            challenge.getMethod())).toList());
  }

  Future<AuthenticationFlow> save(Flow flow, Exchange exchange, Status status, List<Challenge> next) {
    return store.save(flow.toNextStep(flow.entity().toBuilder()
        .setExchange(exchange.getName())
        .setExchangeRevision(exchange.getRevision())
        .setStatus(status.name())
        .build(), next));
  }

  Future<AuthenticationFlow> complete(Flow flow, Result result) {
    return store.save(flow.toNextStep(flow.entity().toBuilder()
        .setAccount(AccountName.create(result.getAccount()).id())
        .setStatus(Status.COMPLETE.name())
        .build(), List.of()));
  }

  <T extends Message> Optional<T> findCredential(Result result, T prototype) {
    try {
      for (Any credential : result.getIssuedList()) {
        if (credential.isSameTypeAs(prototype)) {
          return Optional.of(credential.unpackSameTypeAs(prototype));
        }
      }
      return Optional.empty();
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("Cloudeko IAM issued a credential that cannot be read.", failure);
    }
  }
}
