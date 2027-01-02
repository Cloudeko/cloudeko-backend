package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.SignIn;
import dev.cloudeko.backend.signin.internal.SignInRequest;
import dev.cloudeko.backend.signin.internal.SignInRequest.BrowserSignIn;
import dev.cloudeko.backend.signin.internal.SignInRequest.DeviceSignIn;
import dev.cloudeko.backend.signin.internal.SignInService;
import dev.cloudeko.backend.storage.internal.DeviceAuthorizationBackend;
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
  private final DeviceAuthorizationBackend devices;
  private final InstantSource clock;
  private final SignInFlow signInFlow;
  private final SessionClient sessions;
  private final AccessTokenService accessTokens;

  public SignInServiceImpl(Database database, InstantSource clock, FlowServiceImpl flowService, SessionClient sessions,
      AccessTokenService accessTokens) {
    this.flows = new FlowBackend(database);
    this.devices = new DeviceAuthorizationBackend(database);
    this.clock = clock;
    this.signInFlow = flowService.getSignInFlow();
    this.sessions = sessions;
    this.accessTokens = accessTokens;
  }

  @Override
  public Future<String> start(SignInRequest request, Secret browserSecret) {
    return signInFlow.start(request.toFlow().toBuilder().setCookieHash(browserSecret.hash()).build()).map(flow -> flow
        .entity().getId());
  }

  @Override
  public Future<Optional<String>> findFlow(String providerState) {
    return flows.first(flows.query().where(Filter.and(Filter.eq("provider_state_hash", new Secret(providerState).hash()),
        Filter.gt("expire_time", clock.instant())))).map(entity -> entity.map(FlowEntity::getId));
  }

  @Override
  public Future<Optional<SignIn>> complete(String flow, Secret browserSecret, Secret completionCode) {
    return flows.redeemCompletionCode(flow, browserSecret.hash(), completionCode.hash(), clock.instant()).compose(
        entity -> entity.isPresent() ? complete(entity.get()) : Future.succeededFuture(Optional.empty()));
  }

  private Future<Optional<SignIn>> complete(FlowEntity flow) {
    return accessTokens.getSession(flow.getSession())
        .compose(session -> switch (SignInRequest.create(flow)) {
          case BrowserSignIn request -> Future.succeededFuture(Optional.of(new SignIn(request, session)));
          case DeviceSignIn request -> approve(request, session, flow);
        })
        .recover(failure -> failure instanceof StatusException
            ? Future.succeededFuture(Optional.empty())
            : Future.failedFuture(failure));
  }

  private Future<Optional<SignIn>> approve(DeviceSignIn request, Session session, FlowEntity flow) {
    Filter condition = Filter.and(Filter.eq("user_code", request.userCode()), Filter.eq("session", ""), Filter.gt(
        "expire_time", clock.instant()));
    return sessions.setClient(session.id(), request.client(), request.scope())
        .compose(_ -> devices.execute(devices.update()
            .set("session", session.id())
            .set("encrypted_refresh_token", flow.getEncryptedRefreshToken())
            .where(condition)))
        .compose(count -> count == 1
            ? Future.succeededFuture(Optional.of(new SignIn(request, session)))
            : sessions.end(session.id()).map(Optional.empty()));
  }
}
