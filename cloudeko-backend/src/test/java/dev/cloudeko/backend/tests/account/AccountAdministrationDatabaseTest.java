package dev.cloudeko.backend.tests.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.Factor;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.openid.impl.ClientApplicationServiceImpl;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.tests.signin.FlowDatabaseTest;
import io.vertx.core.Future;
import io.vertx.ext.auth.authentication.CredentialValidationException;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.ext.auth.authentication.UsernamePasswordCredentials;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public abstract class AccountAdministrationDatabaseTest extends FlowDatabaseTest {

  private AccountAdministration accounts;

  @BeforeEach
  void readAccounts() {
    accounts = backend.administration;
  }

  private Throwable authenticate(Tokens tokens) {
    return catchThrowable(() -> accessTokens.authenticate(new TokenCredentials(tokens.getAccessToken())).await(TIMEOUT));
  }

  @Test
  void setsAPasswordAndEndsTheSessions() throws TimeoutException {
    Tokens tokens = signIn("anne");

    accounts.setPassword("anne", "battery staple").await(TIMEOUT);

    assertFailure(authenticate(tokens), GrpcStatus.UNAUTHENTICATED);
    assertFailure(failAnswer(start("sign-in"), password("anne", PASSWORD)), GrpcStatus.PERMISSION_DENIED);
    assertThat(answer(start("sign-in"), password("anne", "battery staple")).hasTokens()).isTrue();
  }

  @Test
  void refusesAShortPassword() {
    assertFailure(catchThrowable(() -> accounts.setPassword("anne", "short").await(TIMEOUT)),
        GrpcStatus.INVALID_ARGUMENT, "8 to 128 characters");
  }

  @Test
  void requiresANewPassword() throws TimeoutException {
    Tokens tokens = signIn("anne");

    accounts.requireNewPassword("anne").await(TIMEOUT);
    accounts.requireNewPassword("anne").await(TIMEOUT);

    assertFailure(authenticate(tokens), GrpcStatus.UNAUTHENTICATED);
    assertThat(answer(start("sign-in"), password("anne", PASSWORD)).getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
  }

  @Test
  void requiresNoNewPasswordAfterOneIsSet() throws TimeoutException {
    accounts.requireNewPassword("anne").await(TIMEOUT);

    accounts.setPassword("anne", "battery staple").await(TIMEOUT);

    assertThat(answer(start("sign-in"), password("anne", "battery staple")).getStatus()).isEqualTo(Status.COMPLETE);
  }

  @Test
  void requiresNoNewPasswordOfAnotherAccount() throws TimeoutException {
    accounts.requireNewPassword("anne").await(TIMEOUT);

    assertThat(signIn("bob").getAccessToken()).isNotEmpty();
  }

  @Test
  void requiresNoNewPasswordOfAnAccountWithoutOne() throws TimeoutException {
    write(ALARM_SERVICE, create(User.newBuilder().setId("carl").setUsername("carl").build()));

    assertFailure(catchThrowable(() -> accounts.requireNewPassword("carl").await(TIMEOUT)),
        GrpcStatus.FAILED_PRECONDITION, "'carl' has no password");
  }

  @Test
  void createsNoAccountWithAShortPassword() throws TimeoutException {
    User carl = User.newBuilder().setId("carl").setUsername("carl").build();

    assertFailure(failWrite(ALARM_SERVICE, create(carl, "short")), GrpcStatus.INVALID_ARGUMENT, "8 to 128 characters");

    assertFailure(catchThrowable(() -> accounts.listFactors("carl").await(TIMEOUT)), GrpcStatus.NOT_FOUND);
  }

  @Test
  void endsOneSession() throws TimeoutException {
    Tokens firstTokens = signIn("anne");
    Tokens secondTokens = signIn("anne");
    Tokens bobTokens = signIn("bob");

    accounts.endSession("anne", firstTokens.getSession()).await(TIMEOUT);

    assertFailure(authenticate(firstTokens), GrpcStatus.UNAUTHENTICATED);
    assertThat(authenticate(secondTokens)).isNull();
    assertThat(accounts.listSessions("anne").await(TIMEOUT)).hasSize(1);
    assertFailure(catchThrowable(() -> accounts.endSession("anne", bobTokens.getSession()).await(TIMEOUT)),
        GrpcStatus.NOT_FOUND);
    assertThat(authenticate(bobTokens)).isNull();
  }

  @Test
  void endsEverySession() throws TimeoutException {
    Tokens firstTokens = signIn("anne");
    Tokens secondTokens = signIn("anne");

    accounts.endSessions("anne").await(TIMEOUT);

    assertFailure(authenticate(firstTokens), GrpcStatus.UNAUTHENTICATED);
    assertFailure(authenticate(secondTokens), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void deletesTheAuthenticatorAppOfALostPhone() throws Exception {
    addTotp(signIn("anne"));
    Factor app = accounts.listFactors("anne").await(TIMEOUT).stream().filter(factor -> factor
        .getMethod() == Method.METHOD_TOTP).findFirst().orElseThrow();

    accounts.deleteFactor("anne", app.getId()).await(TIMEOUT);

    assertThat(accounts.listFactors("anne").await(TIMEOUT)).extracting(Factor::getMethod).containsExactly(
        Method.METHOD_PASSWORD);
    assertThat(answer(start("sign-in"), password("anne", PASSWORD)).getStatus()).isEqualTo(Status.COMPLETE);
  }

  @Test
  void keepsTheLastFactor() throws TimeoutException {
    String password = accounts.listFactors("anne").await(TIMEOUT).getFirst().getId();
    String bobFactor = accounts.listFactors("bob").await(TIMEOUT).getFirst().getId();

    assertFailure(catchThrowable(() -> accounts.deleteFactor("anne", password).await(TIMEOUT)),
        GrpcStatus.FAILED_PRECONDITION, "last");
    assertFailure(catchThrowable(() -> accounts.deleteFactor("anne", bobFactor).await(TIMEOUT)), GrpcStatus.NOT_FOUND);
  }

  @Test
  void needsAnAccountThatExists() {
    assertFailure(catchThrowable(() -> accounts.setPassword("nobody", PASSWORD).await(TIMEOUT)), GrpcStatus.NOT_FOUND,
        "'nobody'");
    assertFailure(catchThrowable(() -> accounts.requireNewPassword("nobody").await(TIMEOUT)), GrpcStatus.NOT_FOUND);
    assertFailure(catchThrowable(() -> accounts.listSessions("nobody").await(TIMEOUT)), GrpcStatus.NOT_FOUND);
    assertFailure(catchThrowable(() -> accounts.listFactors("nobody").await(TIMEOUT)), GrpcStatus.NOT_FOUND);
  }

  private void assertRefused(ClientApplicationService clients, String id, String secret) {
    assertThat(catchThrowable(() -> clients.authenticate(new UsernamePasswordCredentials(id, secret)).await(TIMEOUT)))
        .hasMessage("The client ID or the secret is wrong.");
  }

  @Test
  void refusesCredentialsOfAnotherKind() {
    assertThat(catchThrowable(() -> new ClientApplicationServiceImpl(database).authenticate(new TokenCredentials("x")).await(
        TIMEOUT))).isInstanceOf(CredentialValidationException.class);
    assertThat(catchThrowable(() -> accessTokens.authenticate(new UsernamePasswordCredentials("anne", PASSWORD)).await(
        TIMEOUT))).isInstanceOf(CredentialValidationException.class);
  }

  @Test
  void renewsTheSecretOfAClientApplication() throws TimeoutException {
    ClientApplicationService clients = new ClientApplicationServiceImpl(database);
    write(ALARM_SERVICE, create(ClientApplication.newBuilder().setId("grafana").build()), create(ClientApplication
        .newBuilder().setId("phone").setPublic(true).build()));

    String firstSecret = clients.renewSecret("grafana").await(TIMEOUT);
    String secondSecret = clients.renewSecret("grafana").await(TIMEOUT);

    assertRefused(clients, "grafana", firstSecret);
    assertRefused(clients, "grafana", "");
    assertRefused(clients, "phone", firstSecret);
    assertRefused(clients, "nobody", "");
    assertThat(clients.authenticate(new UsernamePasswordCredentials("grafana", secondSecret)).await(TIMEOUT).subject())
        .isEqualTo(
            "grafana");
    assertThat(clients.authenticate(new UsernamePasswordCredentials("phone", "")).await(TIMEOUT).subject()).isEqualTo(
        "phone");
    assertFailure(catchThrowable(() -> clients.renewSecret("phone").await(TIMEOUT)), GrpcStatus.FAILED_PRECONDITION,
        "public");
    assertFailure(catchThrowable(() -> clients.renewSecret("nobody").await(TIMEOUT)), GrpcStatus.NOT_FOUND);
  }

  @Test
  void keepsThePasswordOfAnAccountThatIsCreatedAgain() throws TimeoutException {
    User anne = User.newBuilder().setId("anne").setUsername("anne").build();

    assertFailure(failWrite(ALARM_SERVICE, create(anne, "battery staple")), GrpcStatus.ALREADY_EXISTS);
    write(ALARM_SERVICE, createIfAbsent(anne, "battery staple"));

    assertThat(answer(start("sign-in"), password("anne", PASSWORD)).hasTokens()).isTrue();
  }

  @Test
  void createsOneAccountWhenManyCallsCreateItTogether() throws TimeoutException {
    User carl = User.newBuilder().setId("carl").setUsername("carl").build();
    List<Future<List<WriteResponse>>> calls = IntStream.range(0, 8).mapToObj(i -> records.write(ALARM_SERVICE, List.of(
        createIfAbsent(carl, "password-" + i)))).toList();
    Future.join(calls).await(TIMEOUT);

    List<Integer> successfulCalls = IntStream.range(0, 8).filter(i -> calls.get(i).result().getFirst().getCount() == 1).boxed()
        .toList();

    assertThat(successfulCalls).hasSize(1);
    assertThat(answer(start("sign-in"), password("carl", "password-" + successfulCalls.getFirst())).hasTokens()).isTrue();
  }

  @Test
  void signsNobodyInWithTheAccountOfAFailedCreation() throws TimeoutException {
    User copy = User.newBuilder().setId("carl").setUsername("anne").build();

    assertFailure(failWrite(ALARM_SERVICE, create(copy, "battery staple")), GrpcStatus.ALREADY_EXISTS);

    assertFailure(failAnswer(start("sign-in"), password("anne", "battery staple")), GrpcStatus.PERMISSION_DENIED);
    assertFailure(failAnswer(start("sign-in"), password("carl", "battery staple")), GrpcStatus.PERMISSION_DENIED);
  }

  @Test
  void endsTheSessionsOfADeletedAccount() throws TimeoutException {
    Tokens tokens = signIn("anne");

    write(ALARM_SERVICE, delete(User.getDefaultInstance(), "anne", ""));

    assertFailure(authenticate(tokens), GrpcStatus.UNAUTHENTICATED);
    assertFailure(failAnswer(start("sign-in"), password("anne", PASSWORD)), GrpcStatus.PERMISSION_DENIED);
    write(ALARM_SERVICE, create(User.newBuilder().setId("anne").setUsername("anne").build()));
    assertFailure(authenticate(tokens), GrpcStatus.UNAUTHENTICATED);
    assertFailure(failAnswer(start("sign-in"), password("anne", PASSWORD)), GrpcStatus.PERMISSION_DENIED);
  }
}
