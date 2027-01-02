package dev.cloudeko.backend.tests.signin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.within;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.storage.internal.FlowBackend;
import dev.cloudeko.backend.storage.v1.FlowEntity;
import io.vertx.core.Future;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeoutException;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class SignInDatabaseTest extends FlowDatabaseTest {

  @ParameterizedTest
  @ValueSource(strings = { "anne", "ANNE", " anne ", "anne@example.com", "Anne@Example.com" })
  void signsInWithAPassword(String identifier) throws TimeoutException {
    AuthenticationFlow flow = answer(start("sign-in"), password(identifier, PASSWORD));

    io.vertx.ext.auth.User account = accessTokens.authenticate(new TokenCredentials(flow.getTokens().getAccessToken()))
        .await(TIMEOUT);

    assertThat(flow.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(flow.getRedirectUrl()).isEmpty();
    assertThat(account.subject()).isEqualTo("anne");
    assertThat(account.principal().getString("sid")).isEqualTo(flow.getTokens().getSession());
    assertThat(account.principal().getLong("auth_time")).isCloseTo(clock.instant().getEpochSecond(), within(10L));
  }

  @Test
  void removesExpiredFlowsWhenANewOneStarts() throws TimeoutException {
    start("sign-in");
    clock.add(Duration.ofMinutes(16));

    AuthenticationFlow flow = start("sign-in");

    FlowBackend flowBackend = new FlowBackend(database);
    assertThat(flowBackend.list(flowBackend.query()).await(TIMEOUT)).extracting(FlowEntity::getId)
        .containsExactly(flow.getId());
  }

  @Test
  void offersTheFirstFactors() throws TimeoutException {
    AuthenticationFlow flow = start("sign-in");

    assertThat(flow.getStatus()).isEqualTo(Status.NEEDS_FIRST_FACTOR);
    assertThat(flow.getChallengesList()).extracting(Challenge::getMethod).containsExactly(Method.METHOD_PASSWORD,
        Method.METHOD_PASSKEY, Method.METHOD_PROVIDER);
    assertThat(challenge(flow, Method.METHOD_PROVIDER).getProvider()).isEqualTo("acme");
    assertThat(getFlow(flow.getId())).isEqualTo(flow);
  }

  @Test
  void showsTheTokensOnce() throws TimeoutException {
    AuthenticationFlow flow = answer(start("sign-in"), password("anne", PASSWORD));

    AuthenticationFlow currentFlow = getFlow(flow.getId());

    assertThat(currentFlow.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(currentFlow.hasTokens()).isFalse();
    assertFailure(failAnswer(currentFlow, password("anne", PASSWORD)), GrpcStatus.INVALID_ARGUMENT, "'COMPLETE'");
  }

  @Test
  void refusesAWrongPasswordLikeAnUnknownAccount() throws TimeoutException {
    AuthenticationFlow flow = start("sign-in");

    Throwable wrongPasswordFailure = failAnswer(flow, password("anne", "wrong password"));
    Throwable unknownAccountFailure = failAnswer(flow, password("nobody", PASSWORD));

    assertFailure(wrongPasswordFailure, GrpcStatus.PERMISSION_DENIED, "The credentials are wrong.");
    assertFailure(unknownAccountFailure, GrpcStatus.PERMISSION_DENIED, "The credentials are wrong.");
    assertThat(getFlow(flow.getId())).isEqualTo(flow);
    assertThat(answer(flow, password("anne", PASSWORD)).getStatus()).isEqualTo(Status.COMPLETE);
  }

  @Test
  void offersAnUnknownAccountTheSameAsAKnownOne() throws TimeoutException {
    AuthenticationFlow knownAccountFlow = answer(start("sign-in"), identifier("anne"));
    AuthenticationFlow unknownAccountFlow = answer(start("sign-in"), identifier("nobody"));

    assertThat(unknownAccountFlow.getStatus()).isEqualTo(knownAccountFlow.getStatus());
    assertThat(unknownAccountFlow.getChallengesList()).extracting(Challenge::getMethod)
        .containsExactlyElementsOf(knownAccountFlow
            .getChallengesList().stream().map(Challenge::getMethod).toList());
    assertThat(challenge(unknownAccountFlow, Method.METHOD_PASSKEY).getPasskeyOptions()).isNotEmpty();
  }

  @Test
  void stopsAfterFiveWrongAnswers() throws TimeoutException {
    AuthenticationFlow flow = start("sign-in");
    for (int i = 0; i < 5; i++) {
      failAnswer(flow, password("anne", "wrong password"));
    }

    assertFailure(failAnswer(flow, password("anne", PASSWORD)), GrpcStatus.RESOURCE_EXHAUSTED);
  }

  @Test
  void asksForTheCodeOfAnAuthenticatorApp() throws Exception {
    SecretKey key = addTotp(signIn("anne"));

    AuthenticationFlow flow = answer(start("sign-in"), password("anne", PASSWORD));

    assertThat(flow.getStatus()).isEqualTo(Status.NEEDS_SECOND_FACTOR);
    assertThat(flow.hasTokens()).isFalse();
    assertThat(flow.getChallengesList()).extracting(Challenge::getMethod).contains(Method.METHOD_TOTP,
        Method.METHOD_RECOVERY_CODE).doesNotContain(Method.METHOD_PASSWORD, Method.METHOD_PROVIDER,
            Method.METHOD_CODE);
    assertFailure(failAnswer(flow, totp("000000")), GrpcStatus.PERMISSION_DENIED);
    assertThat(answer(flow, totp(totpCode(key, Instant.now()))).hasTokens()).isTrue();
  }

  @Test
  void takesNoCodeAsTheFirstFactor() throws Exception {
    SecretKey key = addTotp(signIn("anne"));

    AuthenticationFlow flow = answer(start("sign-in"), identifier("anne"));

    assertFailure(failAnswer(flow, totp(totpCode(key, Instant.now()))), GrpcStatus.INVALID_ARGUMENT, "'TOTP'");
  }

  @Test
  void takesEachRecoveryCodeOnce() throws Exception {
    Tokens tokens = signIn("anne");
    addTotp(tokens);
    AuthenticationFlow codes = start("add-recovery-codes", tokens);
    String firstCode = codes.getRecoveryCodes(0);

    AuthenticationFlow flow = answer(answer(start("sign-in"), password("anne", PASSWORD)), recoveryCode(firstCode));
    AuthenticationFlow secondFlow = answer(start("sign-in"), password("anne", PASSWORD));

    assertThat(codes.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(flow.getStatus()).isEqualTo(Status.COMPLETE);
    assertFailure(failAnswer(secondFlow, recoveryCode(firstCode)), GrpcStatus.PERMISSION_DENIED);
  }

  @Test
  void signsInWithAPasskey() throws Exception {
    Tokens tokens = signIn("anne");
    addTotp(tokens);
    VirtualPasskey passkey = addPasskey(tokens);

    AuthenticationFlow flow = answer(start("sign-in"), identifier("anne"));
    AuthenticationFlow lastFlow = answer(flow, passkey(passkey.use(challenge(flow, Method.METHOD_PASSKEY)
        .getPasskeyOptions())));

    assertThat(lastFlow.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(accessTokens.authenticate(new TokenCredentials(lastFlow.getTokens().getAccessToken())).await(TIMEOUT).subject())
        .isEqualTo("anne");
  }

  @Test
  void needsTheAccountBeforeAPasskey() throws TimeoutException {
    assertFailure(failAnswer(start("sign-in"), passkey("{}")), GrpcStatus.INVALID_ARGUMENT, "username");
  }

  @Test
  void signsInAtAProviderThatTheAccountIsLinkedTo() throws TimeoutException {
    Tokens tokens = signIn("anne");
    AuthenticationFlow link = start("add-provider", tokens);
    answer(link, as(tokens, provider(provider.signIn(challenge(link, Method.METHOD_PROVIDER).getProviderUrl(), "42"))));

    AuthenticationFlow flow = start("sign-in");
    FakeProvider.Callback callback = provider.signIn(challenge(flow, Method.METHOD_PROVIDER).getProviderUrl(), "42");
    AuthenticationFlow lastFlow = answer(flow, provider(callback));

    assertThat(link.getStatus()).isEqualTo(Status.NEEDS_NEW_FACTOR);
    assertThat(accessTokens.authenticate(new TokenCredentials(lastFlow.getTokens().getAccessToken())).await(TIMEOUT).subject())
        .isEqualTo("anne");
  }

  @Test
  void refusesAProviderAccountThatNobodyLinked() throws TimeoutException {
    AuthenticationFlow flow = start("sign-in");
    FakeProvider.Callback callback = provider.signIn(challenge(flow, Method.METHOD_PROVIDER).getProviderUrl(), "42");

    assertFailure(failAnswer(flow, provider(callback)), GrpcStatus.FAILED_PRECONDITION, "not linked");
  }

  @Test
  void refusesTheProviderCodeOfAnotherFlow() throws TimeoutException {
    Tokens tokens = signIn("anne");
    AuthenticationFlow link = start("add-provider", tokens);
    answer(link, as(tokens, provider(provider.signIn(challenge(link, Method.METHOD_PROVIDER).getProviderUrl(), "42"))));
    AuthenticationFlow attackedFlow = start("sign-in");
    AuthenticationFlow flow = start("sign-in");

    FakeProvider.Callback callback = provider.signIn(challenge(attackedFlow, Method.METHOD_PROVIDER).getProviderUrl(),
        "42");

    assertFailure(failAnswer(flow, provider(callback)), GrpcStatus.PERMISSION_DENIED);
  }

  @Test
  void asksForANewPassword() throws TimeoutException {
    backend.administration.requireNewPassword("anne").await(TIMEOUT);

    AuthenticationFlow flow = answer(start("sign-in"), password("anne", PASSWORD));
    Throwable shortPasswordFailure = failAnswer(flow, newPassword("short"));
    AuthenticationFlow lastFlow = answer(flow, newPassword("battery staple"));

    assertThat(flow.getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
    assertThat(flow.hasTokens()).isFalse();
    assertFailure(shortPasswordFailure, GrpcStatus.INVALID_ARGUMENT, "8 to 128 characters");
    assertThat(lastFlow.hasTokens()).isTrue();
    assertFailure(failAnswer(start("sign-in"), password("anne", PASSWORD)), GrpcStatus.PERMISSION_DENIED);
    assertThat(answer(start("sign-in"), password("anne", "battery staple")).getStatus()).isEqualTo(Status.COMPLETE);
  }

  @Test
  void refusesTheExpiredPasswordAsTheNewOne() throws TimeoutException {
    backend.administration.requireNewPassword("anne").await(TIMEOUT);
    AuthenticationFlow flow = answer(start("sign-in"), password("anne", PASSWORD));

    assertFailure(failAnswer(flow, newPassword(PASSWORD)), GrpcStatus.INVALID_ARGUMENT, "the one that has expired");

    assertThat(sessions.listByAccount("anne").await(TIMEOUT)).isEmpty();
    assertThat(answer(flow, newPassword("battery staple")).getStatus()).isEqualTo(Status.COMPLETE);
  }

  @Test
  void asksForANewPasswordAfterTheSecondFactor() throws Exception {
    addTotp(signIn("anne"));
    backend.administration.requireNewPassword("anne").await(TIMEOUT);

    AuthenticationFlow flow = answer(start("sign-in"), password("anne", PASSWORD));

    assertThat(flow.getStatus()).isEqualTo(Status.NEEDS_SECOND_FACTOR);
    assertThat(flow.hasTokens()).isFalse();
  }

  @Test
  void refusesAPasswordThatExpiresDuringTheSignIn() throws TimeoutException {
    AuthenticationFlow flow = answer(start("sign-in"), identifier("anne"));
    backend.administration.requireNewPassword("anne").await(TIMEOUT);

    assertFailure(failAnswer(flow, password("", PASSWORD)), GrpcStatus.FAILED_PRECONDITION, "requires a new password");
    assertThat(sessions.listByAccount("anne").await(TIMEOUT)).isEmpty();
  }

  @Test
  void refusesAProviderWhileTheAccountNeedsANewPassword() throws TimeoutException {
    Tokens tokens = signIn("anne");
    AuthenticationFlow link = start("add-provider", tokens);
    answer(link, as(tokens, provider(provider.signIn(challenge(link, Method.METHOD_PROVIDER).getProviderUrl(), "42"))));
    backend.administration.requireNewPassword("anne").await(TIMEOUT);

    AuthenticationFlow flow = start("sign-in");
    FakeProvider.Callback callback = provider.signIn(challenge(flow, Method.METHOD_PROVIDER).getProviderUrl(), "42");

    assertFailure(failAnswer(flow, provider(callback)), GrpcStatus.FAILED_PRECONDITION, "requires a new password");
  }

  @Test
  void refusesADisabledAccountAndEndsItsSessions() throws TimeoutException {
    Tokens tokens = signIn("anne");

    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").setDisabled(true).build(), "disabled"));

    assertFailure(catchThrowable(() -> accessTokens.authenticate(new TokenCredentials(tokens.getAccessToken())).await(TIMEOUT)),
        GrpcStatus.UNAUTHENTICATED);
    assertFailure(
        catchThrowable(() -> accessTokens.refresh(tokens.getRefreshToken(), Device.getDefaultInstance()).await(TIMEOUT)),
        GrpcStatus.UNAUTHENTICATED);
    assertFailure(failAnswer(start("sign-in"), password("anne", PASSWORD)), GrpcStatus.FAILED_PRECONDITION, "disabled");
    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").build(), "disabled"));
    assertThat(signIn("anne").getAccessToken()).isNotEmpty();
  }

  @Test
  void refusesADisabledAccountThatNeedsANewPassword() throws TimeoutException {
    backend.administration.requireNewPassword("anne").await(TIMEOUT);
    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").setDisabled(true).build(), "disabled"));

    AuthenticationFlow flow = answer(start("sign-in"), password("anne", PASSWORD));

    assertThat(flow.hasTokens()).isFalse();
    assertFailure(failAnswer(flow, newPassword("battery staple")), GrpcStatus.FAILED_PRECONDITION, "disabled");
    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").build(), "disabled"));
    assertFailure(failAnswer(start("sign-in"), password("anne", "battery staple")), GrpcStatus.PERMISSION_DENIED);
    assertThat(answer(start("sign-in"), password("anne", PASSWORD)).getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
  }

  @Test
  void refusesAnAnswerToAnEarlierStep() throws Exception {
    addTotp(signIn("anne"));
    AuthenticationFlow flow = start("sign-in");
    answer(flow, password("anne", PASSWORD));

    assertFailure(failAnswer(flow, password("anne", PASSWORD)), GrpcStatus.ABORTED);
  }

  @Test
  void issuesOneSessionForTwoAnswersAtTheSameTime() throws TimeoutException {
    AuthenticationFlow flow = start("sign-in");

    List<Future<AuthenticationFlow>> answers = List.of(startAnswer(flow), startAnswer(flow), startAnswer(flow));
    Future.join(answers).transform(_ -> Future.succeededFuture()).await(TIMEOUT);

    assertThat(answers).filteredOn(Future::succeeded).hasSize(1);
    assertThat(sessions.listByAccount("anne").await(TIMEOUT)).hasSize(1);
  }

  private Future<AuthenticationFlow> startAnswer(AuthenticationFlow flow) {
    return flows.continueFlow(password("anne", PASSWORD).apply(dev.cloudeko.backend.api.v1.ContinueFlowRequest
        .newBuilder().setId(flow.getId()).setRevision(flow.getRevision())).build());
  }

  @Test
  void forgetsAFlowThatHasExpired() throws TimeoutException {
    AuthenticationFlow flow = start("sign-in");

    clock.add(Duration.ofMinutes(16));

    assertFailure(failAnswer(flow, password("anne", PASSWORD)), GrpcStatus.NOT_FOUND, "expired");
  }

  @Test
  void refusesAFlowThatDoesNotExist() {
    assertFailure(catchThrowable(() -> start("sign-up")), GrpcStatus.NOT_FOUND, "'sign-up'");
    assertFailure(catchThrowable(() -> getFlow("made up")), GrpcStatus.NOT_FOUND);
  }
}
