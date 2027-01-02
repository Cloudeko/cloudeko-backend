package dev.cloudeko.backend.tests.signin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.Delivery;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.api.v1.Tokens;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.common.GrpcStatus;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

public abstract class AccountFlowDatabaseTest extends FlowDatabaseTest {

  private Throwable authenticate(Tokens tokens) {
    return catchThrowable(() -> accessTokens.authenticate(new TokenCredentials(tokens.getAccessToken())).await(TIMEOUT));
  }

  @Test
  void recoversAPasswordWithACode() throws TimeoutException {
    Tokens before = signIn("anne");

    AuthenticationFlow codeFlow = answer(start("recover-password"), sendCode("anne@example.com"));
    Delivery delivery = codeFlow.getDeliveries(0);
    AuthenticationFlow verifiedFlow = answer(codeFlow, code(delivery.getCode()));
    AuthenticationFlow lastFlow = answer(verifiedFlow, newPassword("battery staple"));

    assertThat(delivery.getRecipient()).isEqualTo("anne@example.com");
    assertThat(getFlow(codeFlow.getId()).getDeliveriesList()).isEmpty();
    assertThat(verifiedFlow.getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
    assertThat(lastFlow.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(lastFlow.hasTokens()).isFalse();
    assertFailure(authenticate(before), GrpcStatus.UNAUTHENTICATED);
    assertThat(answer(start("sign-in"), password("anne", "battery staple")).hasTokens()).isTrue();
  }

  @Test
  void sendsNoCodeToAnAccountThatCannotGetOne() throws TimeoutException {
    for (String identifier : new String[] { "nobody@example.com", "bob" }) {
      AuthenticationFlow codeFlow = answer(start("recover-password"), sendCode(identifier));

      assertThat(codeFlow.getStatus()).isEqualTo(Status.NEEDS_FIRST_FACTOR);
      assertThat(codeFlow.getChallengesList()).extracting(Challenge::getMethod).containsExactly(Method.METHOD_CODE);
      assertThat(codeFlow.getDeliveriesList()).isEmpty();
      assertFailure(failAnswer(codeFlow, code("123456")), GrpcStatus.PERMISSION_DENIED);
    }
  }

  @Test
  void refusesAWrongCode() throws TimeoutException {
    AuthenticationFlow codeFlow = answer(start("recover-password"), sendCode("anne"));
    String wrongCode = codeFlow.getDeliveries(0).getCode().equals("000000") ? "000001" : "000000";

    assertFailure(failAnswer(codeFlow, code(wrongCode)), GrpcStatus.PERMISSION_DENIED);
    assertFailure(failAnswer(codeFlow, newPassword("battery staple")), GrpcStatus.INVALID_ARGUMENT, "'NEEDS_NEW_PASSWORD'");
    assertThat(answer(codeFlow, code(codeFlow.getDeliveries(0).getCode())).getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
  }

  @Test
  void takesNoCodeOfRecoveryForASignIn() throws TimeoutException {
    answer(answer(start("recover-password"), sendCode("anne")), sendCode("anne"));
    AuthenticationFlow flow = start("sign-in");

    assertFailure(failAnswer(flow, sendCode("anne")), GrpcStatus.INVALID_ARGUMENT, "'recover-password'");
    assertFailure(failAnswer(flow, code("123456")), GrpcStatus.INVALID_ARGUMENT, "'CODE'");
  }

  @Test
  void changesAPassword() throws TimeoutException {
    Tokens tokens = signIn("anne");
    AuthenticationFlow flow = start("change-password", tokens);

    Throwable wrongPasswordFailure = failAnswer(flow, as(tokens, password("", "wrong password")));
    AuthenticationFlow verifiedFlow = answer(flow, as(tokens, password("", PASSWORD)));
    AuthenticationFlow lastFlow = answer(verifiedFlow, as(tokens, newPassword("battery staple")));

    assertFailure(wrongPasswordFailure, GrpcStatus.PERMISSION_DENIED);
    assertThat(verifiedFlow.getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
    assertThat(lastFlow.getStatus()).isEqualTo(Status.COMPLETE);
    assertFailure(authenticate(tokens), GrpcStatus.UNAUTHENTICATED);
    assertThat(answer(start("sign-in"), password("anne", "battery staple")).hasTokens()).isTrue();
  }

  @Test
  void keepsTheFlowOfAnAccountFromEverybodyElse() throws TimeoutException {
    Tokens anneTokens = signIn("anne");
    Tokens bobTokens = signIn("bob");
    AuthenticationFlow flow = start("add-provider", anneTokens);
    FakeProvider.Callback callback = provider.signIn(challenge(flow, Method.METHOD_PROVIDER).getProviderUrl(), "42");

    assertFailure(failAnswer(flow, as(bobTokens, provider(callback))), GrpcStatus.NOT_FOUND);
    assertFailure(failAnswer(flow, provider(callback)), GrpcStatus.UNAUTHENTICATED);
    assertFailure(catchThrowable(() -> getFlow(flow.getId(), bobTokens)),
        GrpcStatus.NOT_FOUND);
    assertThat(getFlow(flow.getId(), anneTokens)).isEqualTo(flow);
  }

  @Test
  void needsAnAccessTokenToChangeAnAccount() {
    assertFailure(catchThrowable(() -> start("add-totp")), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void refreshesTheTokensOfASession() throws TimeoutException {
    Tokens tokens = signIn("anne");

    Tokens nextTokens = accessTokens.refresh(tokens.getRefreshToken(), Device.getDefaultInstance()).await(TIMEOUT);

    assertThat(nextTokens.getSession()).isEqualTo(tokens.getSession());
    assertThat(nextTokens.getRefreshToken()).isNotEqualTo(tokens.getRefreshToken());
    assertThat(authenticate(nextTokens)).isNull();
  }

  @Test
  void endsTheSessionWhenARefreshTokenComesBack() throws TimeoutException {
    Tokens tokens = signIn("anne");
    Tokens next = accessTokens.refresh(tokens.getRefreshToken(), Device.getDefaultInstance()).await(TIMEOUT);

    assertFailure(
        catchThrowable(() -> accessTokens.refresh(tokens.getRefreshToken(), Device.getDefaultInstance()).await(TIMEOUT)),
        GrpcStatus.UNAUTHENTICATED);
    assertFailure(
        catchThrowable(() -> accessTokens.refresh(next.getRefreshToken(), Device.getDefaultInstance()).await(TIMEOUT)),
        GrpcStatus.UNAUTHENTICATED);
    assertFailure(authenticate(next), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void signsOut() throws TimeoutException {
    Tokens tokens = signIn("anne");
    Tokens other = signIn("anne");

    accessTokens.signOut(tokens.getAccessToken()).await(TIMEOUT);

    assertFailure(authenticate(tokens), GrpcStatus.UNAUTHENTICATED);
    assertThat(authenticate(other)).isNull();
    assertThat(sessions.listByAccount("anne").await(TIMEOUT)).hasSize(1);
  }
}
