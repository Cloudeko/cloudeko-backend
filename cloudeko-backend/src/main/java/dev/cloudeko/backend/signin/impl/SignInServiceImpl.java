package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.SignIn;
import dev.cloudeko.backend.signin.internal.SignInRequest;
import dev.cloudeko.backend.signin.internal.SignInService;
import dev.cloudeko.backend.storage.internal.FlowBackend;
import dev.cloudeko.backend.storage.v1.FlowEntity;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.server.StatusException;
import java.time.InstantSource;
import java.util.Optional;

public class SignInServiceImpl implements SignInService {

  private final FlowBackend flows;
  private final InstantSource clock;
  private final SignInFlow signInFlow;
  private final AccessTokenService accessTokens;

  public SignInServiceImpl(Database database, InstantSource clock, FlowServiceImpl flowService,
      AccessTokenService accessTokens) {
    this.flows = new FlowBackend(database);
    this.clock = clock;
    this.signInFlow = flowService.getSignInFlow();
    this.accessTokens = accessTokens;
  }

  @Override
  public Future<String> start(SignInRequest request, Secret browserSecret) {
    FlowEntity entity = FlowEntity.newBuilder()
        .setClient(request.client())
        .setRedirectUrl(request.redirectUrl())
        .setScope(request.scope())
        .setState(request.state())
        .setNonce(request.nonce())
        .setCodeChallenge(request.codeChallenge())
        .setCookieHash(browserSecret.hash())
        .build();
    return signInFlow.start(entity).map(flow -> flow.entity().getId());
  }

  @Override
  public Future<Optional<String>> findFlow(String providerState) {
    return flows.first(flows.query().where(Filter.and(Filter.eq("provider_state_hash", new Secret(providerState).hash()),
        Filter.gt("expire_time", clock.instant())))).map(entity -> entity.map(FlowEntity::getId));
  }

  @Override
  public Future<Optional<SignIn>> complete(String flow, Secret browserSecret, Secret completionCode) {
    return flows.redeemCompletionCode(flow, browserSecret.hash(), completionCode.hash(), clock.instant()).compose(
        entity -> entity.isPresent() ? findSignIn(entity.get()) : Future.succeededFuture(Optional.empty()));
  }

  private Future<Optional<SignIn>> findSignIn(FlowEntity flow) {
    return accessTokens.getSession(flow.getSession())
        .map(session -> Optional.of(new SignIn(new SignInRequest(flow.getClient(), flow.getRedirectUrl(),
            flow.getScope(), flow.getState(), flow.getNonce(), flow.getCodeChallenge()), session)))
        .recover(failure -> failure instanceof StatusException
            ? Future.succeededFuture(Optional.empty())
            : Future.failedFuture(failure));
  }
}
