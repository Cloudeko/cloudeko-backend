package dev.cloudeko.backend.signin.impl;

import com.google.crypto.tink.Aead;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.access.internal.IamServer;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.account.internal.SecretCipher;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.GetFlowRequest;
import dev.cloudeko.backend.api.v1.StartFlowRequest;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.FlowService;
import dev.cloudeko.backend.storage.internal.FlowBackend;
import dev.cloudeko.data.Database;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.InstantSource;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class FlowServiceImpl implements FlowService {

  private final FlowBackend flows;
  private final FlowStore store;
  private final SignInFlow signInFlow;
  private final Map<String, FlowDefinition> definitionsByName;

  public FlowServiceImpl(Database database, Aead rootKey, InstantSource clock, IamServer iam, AccountService accounts,
      AccessTokenService accessTokens, String issuer,
      boolean hasProviders) {
    ExchangeClient exchanges = iam.getExchangeClient();
    this.flows = new FlowBackend(database);
    SessionClient sessions = iam.getSessionClient();
    SecretCipher cipher = new SecretCipher(rootKey);
    this.store = new FlowStore(database, sessions, cipher, clock);
    this.signInFlow = new SignInFlow(store, exchanges, iam.getAccountClient(), accounts, sessions, cipher, issuer,
        hasProviders);
    Stream<FlowDefinition> definitions = Stream.of(
        signInFlow,
        new PasswordRecoveryFlow(store, exchanges, accounts),
        new PasswordChangeFlow(store, exchanges, accessTokens),
        new FactorFlow(ExchangeClient.ADD_TOTP, store, exchanges, accessTokens),
        new FactorFlow(ExchangeClient.ADD_PASSKEY, store, exchanges, accessTokens),
        new FactorFlow(ExchangeClient.ADD_PROVIDER, store, exchanges, accessTokens),
        new FactorFlow(ExchangeClient.ADD_RECOVERY_CODES, store, exchanges, accessTokens));
    this.definitionsByName = definitions.collect(Collectors.toUnmodifiableMap(FlowDefinition::getName, Function.identity()));
    iam.getIam().addExchangeEndInterceptor(new SignInInterceptor(accounts, iam.getAccountClient()));
  }

  SignInFlow getSignInFlow() {
    return signInFlow;
  }

  @Override
  public Future<AuthenticationFlow> startFlow(StartFlowRequest request) {
    FlowDefinition definition = definitionsByName.get(request.getDefinition());
    if (definition == null) {
      throw new StatusException(GrpcStatus.NOT_FOUND, "Flow '" + request.getDefinition() + "' does not exist.");
    }
    return definition.start(request.getAccessToken());
  }

  @Override
  public Future<AuthenticationFlow> getFlow(GetFlowRequest request) {
    return getStoredFlow(request.getId(), request.getAccessToken()).compose(store::toMessage);
  }

  @Override
  public Future<AuthenticationFlow> continueFlow(ContinueFlowRequest request) {
    return getStoredFlow(request.getId(), request.getAccessToken()).compose(flow -> {
      flow.checkRevision(request.getRevision());
      FlowDefinition definition = definitionsByName.get(flow.entity().getDefinition());
      return Future.succeededFuture().compose(_ -> definition.continueFlow(flow, request)).recover(
          failure -> failure instanceof StatusException status && status.status() == GrpcStatus.PERMISSION_DENIED
              ? flows.updateById(request.getId(), entity -> entity.increment("failure_count", 1)).transform(
                  _ -> Future.failedFuture(failure))
              : Future.failedFuture(failure));
    });
  }

  private Future<Flow> getStoredFlow(String id, String accessToken) {
    return store.find(id).compose(flow -> flow.isEmpty()
        ? Future.succeededFuture(flow)
        : definitionsByName.get(flow.get().entity().getDefinition()).isAllowed(flow.get(), accessToken).map(
            isAllowed -> flow.filter(_ -> isAllowed)))
        .map(flow -> flow.orElseThrow(() -> new StatusException(GrpcStatus.NOT_FOUND,
            "The flow does not exist or has expired. Start a new flow.")));
  }
}
