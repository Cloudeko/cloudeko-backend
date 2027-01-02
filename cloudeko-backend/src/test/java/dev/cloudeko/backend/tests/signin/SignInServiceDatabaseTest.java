package dev.cloudeko.backend.tests.signin;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.signin.internal.SignIn;
import dev.cloudeko.backend.signin.internal.SignInRequest.BrowserSignIn;
import io.netty.handler.codec.http.QueryStringDecoder;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public abstract class SignInServiceDatabaseTest extends FlowDatabaseTest {

  private static final String REDIRECT_URL = "https://grafana.example.com/callback";
  private static final BrowserSignIn REQUEST = new BrowserSignIn("grafana", REDIRECT_URL, "openid email",
      "a b&c", "n-1", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");

  private final Secret browserSecret = Secret.create();

  @BeforeEach
  void createClientApplication() throws TimeoutException {
    write(ALARM_SERVICE, create(ClientApplication.newBuilder().setId("grafana").setDisplayName("Grafana").addRedirectUrls(
        REDIRECT_URL).addScopes("openid").addScopes("email").build()));
  }

  private String start() throws TimeoutException {
    return signIns.start(REQUEST, browserSecret).await(TIMEOUT);
  }

  private Secret signInWithPassword(String flow) throws TimeoutException {
    AuthenticationFlow lastFlow = answer(getFlow(flow), password("anne", PASSWORD));
    return new Secret(new QueryStringDecoder(lastFlow.getRedirectUrl()).parameters().get("completion_code").getFirst());
  }

  private Optional<SignIn> complete(String flow, Secret secret, Secret completionCode) throws TimeoutException {
    return signIns.complete(flow, secret, completionCode).await(TIMEOUT);
  }

  @Test
  void startsAFlowForTheLoginPage() throws TimeoutException {
    AuthenticationFlow flow = getFlow(start());

    assertThat(flow.getStatus()).isEqualTo(Status.NEEDS_FIRST_FACTOR);
    assertThat(flow.getClientName()).isEqualTo("Grafana");
  }

  @Test
  void returnsTheRequestAndTheSessionOfACompleteSignIn() throws TimeoutException {
    String flow = start();
    Secret code = signInWithPassword(flow);

    SignIn signIn = complete(flow, browserSecret, code).orElseThrow();

    assertThat(signIn.request()).isEqualTo(REQUEST);
    assertThat(signIn.session().account()).isEqualTo("anne");
    assertThat(sessions.find(signIn.session().id()).await(TIMEOUT)).isPresent();
  }

  @Test
  void completesASignInOnce() throws TimeoutException {
    String flow = start();
    Secret code = signInWithPassword(flow);

    assertThat(complete(flow, browserSecret, code)).isPresent();
    assertThat(complete(flow, browserSecret, code)).isEmpty();
  }

  @Test
  void completesNothingWithAWrongSecret() throws TimeoutException {
    String flow = start();
    Secret code = signInWithPassword(flow);

    assertThat(complete(flow, Secret.create(), code)).isEmpty();
    assertThat(complete(flow, browserSecret, Secret.create())).isEmpty();
    assertThat(complete("made up", browserSecret, code)).isEmpty();
    assertThat(complete(flow, browserSecret, code)).isPresent();
  }

  @Test
  void completesNothingWithTheCodeOfAnotherFlow() throws TimeoutException {
    String firstFlow = start();
    String secondFlow = start();
    Secret firstCode = signInWithPassword(firstFlow);
    Secret secondCode = signInWithPassword(secondFlow);

    assertThat(complete(firstFlow, browserSecret, secondCode)).isEmpty();
    assertThat(complete(secondFlow, browserSecret, secondCode)).isPresent();
    assertThat(complete(firstFlow, browserSecret, firstCode)).isPresent();
  }

  @Test
  void completesNothingBeforeThePersonHasSignedIn() throws TimeoutException {
    assertThat(complete(start(), browserSecret, Secret.create())).isEmpty();
  }

  @Test
  void completesNothingAfterTheFlowHasExpired() throws TimeoutException {
    String flow = start();
    Secret code = signInWithPassword(flow);
    clock.add(Duration.ofMinutes(16));

    assertThat(complete(flow, browserSecret, code)).isEmpty();
  }

  @Test
  void completesNothingAfterTheSessionHasEnded() throws TimeoutException {
    String flow = start();
    Secret code = signInWithPassword(flow);
    sessions.endByAccount("anne").await(TIMEOUT);

    assertThat(complete(flow, browserSecret, code)).isEmpty();
  }

  @Test
  void completesNothingForADisabledAccount() throws TimeoutException {
    String flow = start();
    Secret code = signInWithPassword(flow);
    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").setDisabled(true).build(), "disabled"));

    assertThat(complete(flow, browserSecret, code)).isEmpty();
  }

  @Test
  void findsTheFlowThatSentTheBrowserToAProvider() throws TimeoutException {
    String flow = start();
    FakeProvider.Callback callback = provider.signIn(challenge(getFlow(flow), Method.METHOD_PROVIDER).getProviderUrl(),
        "42");

    assertThat(signIns.findFlow(callback.state()).await(TIMEOUT)).contains(flow);
    assertThat(signIns.findFlow("made up").await(TIMEOUT)).isEmpty();
  }

  @Test
  void findsNoFlowThatHasExpired() throws TimeoutException {
    FakeProvider.Callback callback = provider.signIn(challenge(getFlow(start()), Method.METHOD_PROVIDER).getProviderUrl(),
        "42");
    clock.add(Duration.ofMinutes(16));

    assertThat(signIns.findFlow(callback.state()).await(TIMEOUT)).isEmpty();
  }
}
