package dev.cloudeko.backend.tests.openid;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.within;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Session;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.examples.v1.User;
import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.ext.web.client.HttpResponse;
import io.vertx.ext.web.client.WebClientSession;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class DeviceSignInDatabaseTest extends OpenIdServerDatabaseTest {

  private static final String DEVICE_CODE = "urn:ietf:params:oauth:grant-type:device_code";

  @BeforeEach
  void createCommandLineTool() throws TimeoutException {
    write(ALARM_SERVICE, create(createTool("plant", "Plant command line")), create(createTool("other", "Other")), create(
        ClientApplication.newBuilder().setId("wiki").setPublic(true).addRedirectUrls("https://wiki.example.com/callback")
            .addScopes("openid").build()));
  }

  private ClientApplication createTool(String id, String name) {
    return ClientApplication.newBuilder().setId(id).setDisplayName(name).setPublic(true).setDeviceSignIn(true).addAllScopes(
        List.of("openid", "profile", "email")).build();
  }

  private HttpResponse<Buffer> requestCodes(String client, String scope) throws TimeoutException {
    return sendForm("/oauth2/device_authorization", Map.of("client_id", client, "scope", scope), "");
  }

  private JsonObject startOnDevice() throws TimeoutException {
    HttpResponse<Buffer> response = requestCodes("plant", "openid profile");
    assertThat(response.statusCode()).as(response.bodyAsString()).isEqualTo(200);
    return response.bodyAsJsonObject();
  }

  private HttpResponse<Buffer> poll(String client, JsonObject codes) throws TimeoutException {
    return sendTokenRequest(Map.of("grant_type", DEVICE_CODE, "client_id", client, "device_code", codes.getString(
        "device_code")));
  }

  private HttpResponse<Buffer> refresh(String client, String refreshToken) throws TimeoutException {
    return sendTokenRequest(Map.of("grant_type", "refresh_token", "client_id", client, "refresh_token", refreshToken));
  }

  private HttpResponse<Buffer> sendTokenRequest(Map<String, String> form) throws TimeoutException {
    return call(client, HttpMethod.POST, ISSUER + "/oauth2/token").putHeader("User-Agent", "plant/1.0").sendForm(MultiMap
        .caseInsensitiveMultiMap().addAll(form)).await(TIMEOUT);
  }

  private JsonObject getTokens(HttpResponse<Buffer> response) {
    assertThat(response.statusCode()).as(response.bodyAsString()).isEqualTo(200);
    return response.bodyAsJsonObject();
  }

  private HttpResponse<Buffer> confirm(WebClientSession browser, String userCode) throws TimeoutException {
    return call(browser, HttpMethod.POST, ISSUER + "/oauth2/device").sendForm(MultiMap.caseInsensitiveMultiMap().add(
        "user_code", userCode)).await(TIMEOUT);
  }

  private String startInBrowser(WebClientSession browser, JsonObject codes) throws TimeoutException {
    assertThat(call(browser, HttpMethod.GET, codes.getString("verification_uri_complete")).send().await(TIMEOUT)
        .statusCode()).isEqualTo(200);
    return getFlowId(confirm(browser, codes.getString("user_code")));
  }

  private void signInInBrowser(JsonObject codes) throws TimeoutException {
    HttpResponse<Buffer> lastPage = get(completeFlow(startInBrowser(browser, codes)));
    assertThat(lastPage.statusCode()).isEqualTo(200);
    assertThat(lastPage.bodyAsString()).contains("You are signed in");
  }

  private List<Session> listSessions() throws TimeoutException {
    return sessions.listByAccount("anne").await(TIMEOUT);
  }

  @Test
  void signsSomebodyInOnADevice() throws Exception {
    JsonObject codes = startOnDevice();
    assertError(poll("plant", codes), 400, "authorization_pending");
    signInInBrowser(codes);

    JsonObject tokens = getTokens(poll("plant", codes));
    JsonObject idToken = verify(tokens.getString("id_token"));

    assertThat(tokens.fieldNames()).containsExactlyInAnyOrder("access_token", "refresh_token", "id_token", "token_type",
        "expires_in", "scope");
    assertThat(tokens.getString("scope")).isEqualTo("openid profile");
    assertThat(tokens.getInteger("expires_in")).isCloseTo(300, within(100));
    assertThat(idToken.getString("aud")).isEqualTo("plant");
    assertThat(idToken.getString("sub")).isEqualTo("anne");
    io.vertx.ext.auth.User user = accessTokens.authenticate(new TokenCredentials(tokens.getString("access_token"))).await(
        TIMEOUT);
    assertThat(user.subject()).isEqualTo("anne");
    assertThat(user.principal().getString("sid")).isEqualTo(idToken.getString("sid"));
  }

  @Test
  void describesTheCodesOfADevice() throws TimeoutException {
    JsonObject codes = startOnDevice();
    String userCode = codes.getString("user_code");

    assertThat(userCode).matches("[B-DF-HJ-NP-TV-Z]{4}-[B-DF-HJ-NP-TV-Z]{4}");
    assertThat(codes.getString("verification_uri")).isEqualTo(ISSUER + "/oauth2/device");
    assertThat(codes.getString("verification_uri_complete")).isEqualTo(ISSUER + "/oauth2/device?user_code=" + userCode);
    assertThat(codes.getInteger("expires_in")).isEqualTo(900);
    assertThat(codes.getInteger("interval")).isEqualTo(5);
    assertThat(startOnDevice().getString("user_code")).isNotEqualTo(userCode);
  }

  @Test
  void showsTheApplicationAndTheCodeBeforeTheSignIn() throws TimeoutException {
    JsonObject codes = startOnDevice();

    HttpResponse<Buffer> page = get(codes.getString("verification_uri_complete"));

    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.bodyAsString()).contains("Sign in to Plant command line?", codes.getString("user_code"));
    assertThat(page.getHeader("Content-Security-Policy")).contains("default-src 'none'", "frame-ancestors 'none'");
    assertThat(getFlow(getFlowId(confirm(browser, codes.getString("user_code")))).getClientName()).isEqualTo(
        "Plant command line");
  }

  @Test
  void escapesTheNameOfTheApplication() throws TimeoutException {
    write(ALARM_SERVICE, create(createTool("evil", "<script>alert('x')</script> & co")));
    JsonObject codes = requestCodes("evil", "openid").bodyAsJsonObject();

    assertThat(get(codes.getString("verification_uri_complete")).bodyAsString()).doesNotContain("<script", "alert('x')")
        .contains("&lt;script&gt;");
  }

  @Test
  void ignoresTheContentTypeOfARequestForThePage() throws TimeoutException {
    HttpResponse<Buffer> page = call(browser, HttpMethod.GET, ISSUER + "/oauth2/device").putHeader("Content-Type",
        "application/x-www-form-urlencoded").sendBuffer(Buffer.buffer("a=b")).await(TIMEOUT);

    assertThat(page.statusCode()).isEqualTo(200);
  }

  @Test
  void asksForACodeWhenTheAddressHasNone() throws TimeoutException {
    HttpResponse<Buffer> page = get(ISSUER + "/oauth2/device");

    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.bodyAsString()).contains("name=\"user_code\"");
  }

  @Test
  void acceptsACodeThatIsTypedDifferently() throws TimeoutException {
    String userCode = startOnDevice().getString("user_code");

    for (String typedCode : List.of(userCode.toLowerCase(), userCode.replace("-", ""), " " + userCode.replace("-", " "))) {
      assertThat(call(browser, HttpMethod.GET, ISSUER + "/oauth2/device").addQueryParam("user_code", typedCode).send().await(
          TIMEOUT).bodyAsString()).as(typedCode).contains(userCode);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "BBBB-BBBB", "B", "1234", "<b>", "%27" })
  void asksAgainForAWrongCode(String userCode) throws TimeoutException {
    HttpResponse<Buffer> page = call(browser, HttpMethod.GET, ISSUER + "/oauth2/device").addQueryParam("user_code", userCode)
        .send().await(TIMEOUT);

    assertThat(page.statusCode()).isEqualTo(400);
    assertThat(page.bodyAsString()).contains("The code is wrong or has expired.").doesNotContain("<b>");
  }

  @Test
  void startsNoSignInFromTheFormOfAnotherSite() throws TimeoutException {
    HttpResponse<Buffer> page = confirm(browser, startOnDevice().getString("user_code"));

    assertThat(page.statusCode()).isEqualTo(400);
    assertThat(page.getHeader("Location")).isNull();
  }

  @Test
  void needsAFullSignInInABrowserThatIsSignedIn() throws TimeoutException {
    JsonObject firstCodes = startOnDevice();
    signInInBrowser(firstCodes);

    assertThat(getFlow(startInBrowser(browser, startOnDevice())).getStatus()).isEqualTo(Status.NEEDS_FIRST_FACTOR);
  }

  @Test
  void givesTheLoginPageNoTokens() throws TimeoutException {
    AuthenticationFlow flow = answer(getFlow(startInBrowser(browser, startOnDevice())), password("anne", PASSWORD));

    assertThat(flow.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(flow.hasTokens()).isFalse();
    assertThat(flow.getRedirectUrl()).startsWith(ISSUER);
  }

  @Test
  void keepsTheBrowserSignedOut() throws TimeoutException {
    HttpResponse<Buffer> page = get(completeFlow(startInBrowser(browser, startOnDevice())));

    assertThat(page.cookies()).noneMatch(cookie -> cookie.contains("session"));
  }

  @Test
  void givesTheTokensOnce() throws TimeoutException {
    JsonObject codes = startOnDevice();
    signInInBrowser(codes);

    getTokens(poll("plant", codes));

    assertError(poll("plant", codes), 400, "expired_token");
    assertThat(listSessions()).hasSize(1);
  }

  @Test
  void listsTheSessionOfADevice() throws TimeoutException {
    JsonObject codes = startOnDevice();
    AuthenticationFlow flow = getFlow(startInBrowser(browser, codes));
    get(answer(flow, request -> password("anne", PASSWORD).apply(request.setDevice(Device.newBuilder().setAddress(
        "192.0.2.1").setUserAgent("Firefox")))).getRedirectUrl());

    assertThat(listSessions()).singleElement().satisfies(session -> {
      assertThat(session.getClient()).isEqualTo("plant");
      assertThat(session.hasDevice()).isFalse();
    });
    getTokens(poll("plant", codes));

    assertThat(listSessions()).singleElement().satisfies(session -> assertThat(session.getDevice()).isEqualTo(Device
        .newBuilder().setUserAgent("plant/1.0").build()));
  }

  @Test
  void refreshesTheTokensOfADevice() throws Exception {
    JsonObject codes = startOnDevice();
    signInInBrowser(codes);
    JsonObject tokens = getTokens(poll("plant", codes));

    JsonObject nextTokens = getTokens(refresh("plant", tokens.getString("refresh_token")));

    assertThat(verify(nextTokens.getString("id_token")).getString("sid")).isEqualTo(verify(tokens.getString("id_token"))
        .getString("sid"));
    assertThat(accessTokens.authenticate(new TokenCredentials(nextTokens.getString("access_token"))).await(TIMEOUT)
        .subject()).isEqualTo("anne");
    assertError(refresh("plant", tokens.getString("refresh_token")), 400, "invalid_grant");
    assertError(refresh("plant", nextTokens.getString("refresh_token")), 400, "invalid_grant");
    assertThat(listSessions()).isEmpty();
  }

  @Test
  void leavesTheIdTokenOutWithoutItsScope() throws TimeoutException {
    JsonObject codes = requestCodes("plant", "").bodyAsJsonObject();
    signInInBrowser(codes);

    assertThat(getTokens(poll("plant", codes)).fieldNames()).contains("access_token", "refresh_token").doesNotContain(
        "id_token");
  }

  @Test
  void readsTheProfileWithTheTokenOfADevice() throws TimeoutException {
    JsonObject codes = startOnDevice();
    signInInBrowser(codes);

    assertThat(getUserInfo(getTokens(poll("plant", codes)).getString("access_token")).bodyAsJsonObject()).isEqualTo(
        new JsonObject().put("sub", "anne").put("preferred_username", "anne"));
  }

  @Test
  void endsWithTheSession() throws TimeoutException {
    JsonObject codes = startOnDevice();
    signInInBrowser(codes);
    JsonObject tokens = getTokens(poll("plant", codes));

    sessions.end(listSessions().getFirst().getId()).await(TIMEOUT);

    assertError(refresh("plant", tokens.getString("refresh_token")), 400, "invalid_grant");
    assertFailure(catchThrowable(() -> accessTokens.authenticate(new TokenCredentials(tokens.getString("access_token")))
        .await(TIMEOUT)), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void failsWhenTheSessionEndsBeforeTheDeviceAsks() throws TimeoutException {
    JsonObject codes = startOnDevice();
    signInInBrowser(codes);
    sessions.endByAccount("anne").await(TIMEOUT);

    assertError(poll("plant", codes), 400, "invalid_grant");
  }

  @Test
  void failsForADisabledAccount() throws TimeoutException {
    JsonObject codes = startOnDevice();
    signInInBrowser(codes);
    JsonObject tokens = getTokens(poll("plant", codes));
    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").setDisabled(true).build(), "disabled"));

    assertError(refresh("plant", tokens.getString("refresh_token")), 400, "invalid_grant");
  }

  @Test
  void keepsTheCodesOfAnotherApplication() throws TimeoutException {
    JsonObject codes = startOnDevice();
    signInInBrowser(codes);

    assertError(poll("other", codes), 400, "invalid_grant");
    getTokens(poll("plant", codes));
  }

  @Test
  void endsTheSessionWhenAnotherApplicationUsesItsRefreshToken() throws TimeoutException {
    JsonObject codes = startOnDevice();
    signInInBrowser(codes);

    assertError(refresh("other", getTokens(poll("plant", codes)).getString("refresh_token")), 400, "invalid_grant");
    assertThat(listSessions()).isEmpty();
  }

  @Test
  void refreshesNoTokensOfAnotherKindOfSession() throws TimeoutException {
    Tokens tokens = signIn("anne");

    assertError(refresh("plant", tokens.getRefreshToken()), 400, "invalid_grant");
    assertThat(listSessions()).isEmpty();
  }

  @Test
  void needsTheOptionOfTheClientApplication() throws TimeoutException {
    JsonObject codes = startOnDevice();

    assertError(requestCodes("wiki", "openid"), 400, "unauthorized_client");
    assertError(poll("wiki", codes), 400, "unauthorized_client");
    assertError(refresh("wiki", signIn("anne").getRefreshToken()), 400, "unauthorized_client");
    assertThat(listSessions()).hasSize(1);
  }

  @Test
  void needsTheSecretOfAConfidentialClientApplication() throws TimeoutException {
    write(ALARM_SERVICE, create(createTool("agent", "Agent").toBuilder().setPublic(false).build()));
    String secret = clients.renewSecret("agent").await(TIMEOUT);

    assertError(requestCodes("agent", "openid"), 401, "invalid_client");
    assertThat(sendForm("/oauth2/device_authorization", Map.of("scope", "openid"), createBasicCredentials("agent", secret))
        .statusCode()).isEqualTo(200);
  }

  @Test
  void refusesAWrongRequest() throws TimeoutException {
    assertError(requestCodes("plant", "openid admin"), 400, "invalid_scope");
    assertError(requestCodes("made-up", "openid"), 401, "invalid_client");
    assertError(poll("plant", new JsonObject().put("device_code", "made up")), 400, "expired_token");
    assertError(sendTokenRequest(Map.of("grant_type", DEVICE_CODE, "client_id", "plant")), 400, "invalid_request");
    assertError(sendTokenRequest(Map.of("grant_type", "refresh_token", "client_id", "plant")), 400, "invalid_request");
    assertError(refresh("plant", "made up"), 400, "invalid_grant");
    assertError(sendTokenRequest(Map.of("grant_type", "password", "client_id", "plant")), 400, "unsupported_grant_type");
  }

  @Test
  void expiresAfterFifteenMinutes() throws TimeoutException {
    JsonObject codes = startOnDevice();
    clock.add(Duration.ofMinutes(14));
    assertError(poll("plant", codes), 400, "authorization_pending");
    clock.add(Duration.ofMinutes(2));

    assertError(poll("plant", codes), 400, "expired_token");
    assertThat(get(codes.getString("verification_uri_complete")).statusCode()).isEqualTo(400);
  }

  @Test
  void endsASessionThatTheDeviceNeverAskedFor() throws TimeoutException {
    signInInBrowser(startOnDevice());
    assertThat(listSessions()).hasSize(1);
    clock.add(Duration.ofMinutes(16));

    startOnDevice();

    assertThat(listSessions()).isEmpty();
  }

  @Test
  void endsASessionWhoseBrowserNeverReturned() throws TimeoutException {
    completeFlow(startInBrowser(browser, startOnDevice()));
    assertThat(listSessions()).hasSize(1);
    clock.add(Duration.ofMinutes(16));

    start("sign-in");

    assertThat(listSessions()).isEmpty();
  }

  @Test
  void endsTheSessionWhenTheCodeExpiresDuringTheSignIn() throws TimeoutException {
    JsonObject codes = startOnDevice();
    clock.add(Duration.ofMinutes(10));
    String redirectUrl = completeFlow(startInBrowser(browser, codes));
    clock.add(Duration.ofMinutes(6));

    assertThat(get(redirectUrl).statusCode()).isEqualTo(400);
    assertThat(listSessions()).isEmpty();
  }

  @Test
  void signsInOnlyTheFirstPersonWithACode() throws TimeoutException {
    JsonObject codes = startOnDevice();
    WebClientSession otherBrowser = WebClientSession.create(client);
    String bobRedirectUrl = answer(getFlow(startInBrowser(otherBrowser, codes)), password("bob", PASSWORD)).getRedirectUrl();
    signInInBrowser(codes);

    assertThat(call(otherBrowser, HttpMethod.GET, bobRedirectUrl).send().await(TIMEOUT).statusCode()).isEqualTo(400);
    assertThat(accessTokens.authenticate(new TokenCredentials(getTokens(poll("plant", codes)).getString("access_token")))
        .await(TIMEOUT).subject()).isEqualTo("anne");
    assertThat(sessions.listByAccount("bob").await(TIMEOUT)).isEmpty();
  }
}
