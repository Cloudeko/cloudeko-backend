package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.AccountClient;
import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.Account;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.account.internal.SecretCipher;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.storage.v1.FlowEntity;
import dev.cloudeko.iam.authentication.v1.Exchange;
import dev.cloudeko.iam.authentication.v1.Factor;
import dev.cloudeko.iam.authentication.v1.Result;
import dev.cloudeko.iam.authentication.v1.TokenSet;
import io.vertx.core.Future;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

class SignInFlow extends FlowDefinition {
  private final AccountClient client;
  private final AccountService accounts;
  private final SessionClient sessions;
  private final SecretCipher cipher;
  private final String issuer;
  private final boolean hasProviders;

  SignInFlow(FlowStore store, ExchangeClient exchanges, AccountClient client, AccountService accounts, SessionClient sessions,
      SecretCipher cipher, String issuer, boolean hasProviders) {
    super("sign-in", store, exchanges);
    this.client = client;
    this.accounts = accounts;
    this.sessions = sessions;
    this.cipher = cipher;
    this.issuer = issuer;
    this.hasProviders = hasProviders;
  }

  @Override
  Future<AuthenticationFlow> start(String accessToken) {
    return start(FlowEntity.getDefaultInstance()).compose(store::toMessage);
  }

  Future<Flow> start(FlowEntity request) {
    FlowEntity flow = request.toBuilder().setDefinition(getName()).setStatus(Status.NEEDS_FIRST_FACTOR.name()).build();
    List<Challenge> first = Stream.of(Method.METHOD_PASSWORD, Method.METHOD_PASSKEY).map(method -> Challenge.newBuilder()
        .setMethod(method).build()).toList();
    if (!hasProviders) {
      return store.insert(flow, first);
    }
    return exchanges.start(ExchangeClient.SIGN_IN_AT_PROVIDER).compose(exchange -> {
      Stream<Challenge> providerChallenges = new ExchangeStep(exchange).getChallenges().stream().filter(
          challenge -> challenge.getMethod() == Method.METHOD_PROVIDER);
      return store.insert(flow.toBuilder().setProviderExchange(exchange.getName()).build(), Stream.concat(first.stream(),
          providerChallenges).toList());
    });
  }

  @Override
  Future<AuthenticationFlow> continueFlow(Flow flow, ContinueFlowRequest request) {
    if (request.hasIdentifier()) {
      return startExchange(flow, request.getIdentifier().getIdentifier()).compose(exchange -> saveFirstFactors(flow, exchange));
    }
    if (request.hasPassword() && !request.getPassword().getIdentifier().isEmpty()) {
      return startExchange(flow, request.getPassword().getIdentifier()).compose(exchange -> continueExchange(flow, exchange
          .getName(), exchange.getRevision(), request));
    }
    boolean isFirstStep = flow.hasStatus(Status.NEEDS_FIRST_FACTOR);
    return request.hasProvider() && isFirstStep && !flow.entity().getProviderExchange().isEmpty()
        ? continueExchange(flow, flow.entity().getProviderExchange(), 1, request)
        : super.continueFlow(flow, request);
  }

  @Override
  Future<AuthenticationFlow> complete(Flow flow, Result result) {
    Tokens tokens = sessions.toTokens(findCredential(result, TokenSet.getDefaultInstance()).orElseThrow(
        () -> new IllegalStateException("Cloudeko IAM issued no tokens for a sign-in.")));
    FlowEntity.Builder changes = flow.entity().toBuilder().setSession(tokens.getSession());
    String redirectUrl = "";
    if (!flow.entity().getClient().isEmpty()) {
      Secret code = Secret.create();
      changes.setCompletionCodeHash(code.hash());
      redirectUrl = issuer + "/oauth2/continue?flow=" + flow.entity().getId() + "&completion_code=" + code.value();
    }
    AuthenticationFlow.Builder stepChanges = AuthenticationFlow.newBuilder().setRedirectUrl(redirectUrl);
    String userCode = flow.entity().getUserCode();
    if (userCode.isEmpty()) {
      stepChanges.setTokens(tokens);
    } else {
      changes.setEncryptedRefreshToken(cipher.encrypt(userCode, tokens.getRefreshToken().getBytes(StandardCharsets.UTF_8)));
    }
    return super.complete(new Flow(changes.build(), flow.challenges()), result)
        .map(step -> step.toBuilder().mergeFrom(stepChanges.build()).build())
        .recover(failure -> sessions.end(tokens.getSession()).transform(_ -> Future.failedFuture(failure)));
  }

  private Future<AuthenticationFlow> saveFirstFactors(Flow flow, Exchange exchange) {
    Stream<Challenge> factors = new ExchangeStep(exchange).getChallenges().stream()
        .filter(challenge -> FIRST_FACTORS.contains(challenge
            .getMethod()));
    Stream<Challenge> providerChallenges = flow.challenges().stream().filter(
        challenge -> challenge.getMethod() == Method.METHOD_PROVIDER);
    return save(flow, exchange, Status.NEEDS_FIRST_FACTOR, Stream.concat(factors, providerChallenges).toList());
  }

  private Future<AuthenticationFlow> continueExchange(Flow flow, String exchange, long revision, ContinueFlowRequest request) {
    return exchanges.continueExchange(exchange, revision, ChallengeAnswer.create(request).message(), request.getDevice())
        .compose(next -> saveNextStep(flow, next));
  }

  private Future<Exchange> startExchange(Flow flow, String identifier) {
    flow.checkStatus(Status.NEEDS_FIRST_FACTOR);
    return accounts.findByIdentifier(identifier).compose(existingAccount -> {
      AccountName account = new AccountName(existingAccount.map(Account::id).orElseGet(() -> "account-" + UUID.randomUUID()));
      return getExchangeDefinition(account).compose(exchange -> exchanges.startWithIdentifier(exchange, account));
    });
  }

  private Future<String> getExchangeDefinition(AccountName account) {
    return client.listFactors(account).map(factors -> {
      boolean hasTotp = factors.stream().anyMatch(factor -> factor.getKind() == Factor.Kind.TOTP);
      String exchange = hasTotp ? ExchangeClient.SIGN_IN_WITH_TWO_FACTORS : ExchangeClient.SIGN_IN;
      return factors.stream().anyMatch(Factor::getExpired) ? exchange + ExchangeClient.NEW_PASSWORD_SUFFIX : exchange;
    });
  }
}
