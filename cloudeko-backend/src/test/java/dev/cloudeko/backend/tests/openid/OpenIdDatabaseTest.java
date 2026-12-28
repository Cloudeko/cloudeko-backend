package dev.cloudeko.backend.tests.openid;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.openid.impl.AuthorizationCodeServiceImpl;
import dev.cloudeko.backend.openid.impl.ClientApplicationServiceImpl;
import dev.cloudeko.backend.openid.impl.OpenIdProvider;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.signin.impl.TokenServiceImpl;
import dev.cloudeko.backend.storage.internal.AuthorizationCodeBackend;
import dev.cloudeko.backend.storage.v1.AuthorizationCodeEntity;
import dev.cloudeko.backend.tests.signin.FlowDatabaseTest;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.pkitesting.CertificateBuilder;
import io.netty.pkitesting.X509Bundle;
import io.vertx.core.Future;
import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerOptions;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.PemKeyCertOptions;
import io.vertx.core.net.PemTrustOptions;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.auth.JWTOptions;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.ext.auth.authentication.UsernamePasswordCredentials;
import io.vertx.ext.auth.jwt.JWTAuth;
import io.vertx.ext.auth.jwt.JWTAuthOptions;
import io.vertx.ext.web.client.HttpRequest;
import io.vertx.ext.web.client.HttpResponse;
import io.vertx.ext.web.client.WebClient;
import io.vertx.ext.web.client.WebClientOptions;
import io.vertx.ext.web.client.WebClientSession;
import io.vertx.grpc.common.GrpcStatus;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class OpenIdDatabaseTest extends FlowDatabaseTest {

  private static final String LOGIN_URL = "https://console.example.com/login";
  private static final String GRAFANA = "https://grafana.example.com/login/generic_oauth";
  private static final String PHONE = "com.example.phone:/callback?source=backend";
  private static final String VERIFIER = "a-verifier-of-forty-three-characters-or-more";

  private HttpServer server;
  private WebClient client;
  private WebClientSession browser;
  private AuthorizationCodeService codes;
  private String secret;

  @BeforeEach
  void startProvider() throws Exception {
    X509Bundle bundle = new CertificateBuilder().subject("CN=plant.example.com").addSanDnsName("plant.example.com")
        .setIsCertificateAuthority(true).buildSelfSigned();
    Buffer certificate = Buffer.buffer(bundle.getCertificatePathPEM());
    Buffer key = Buffer.buffer(bundle.getPrivateKeyPEM());
    ClientApplicationService clients = new ClientApplicationServiceImpl(database);
    codes = new AuthorizationCodeServiceImpl(database, clock, ISSUER);
    server = vertx
        .createHttpServer(new HttpServerOptions().setSsl(true)
            .setKeyCertOptions(new PemKeyCertOptions().addCertValue(certificate).addKeyValue(key)))
        .requestHandler(new OpenIdProvider(signIns, backend.accounts, sessions, accessTokens, iam.getKeyClient(),
            new TokenServiceImpl(iam.getKeyClient(), clock, ISSUER), clients, codes, clock, ISSUER,
            LOGIN_URL).createRouter(vertx))
        .listen(0).await(
            TIMEOUT);
    client = WebClient.create(vertx,
        new WebClientOptions().setFollowRedirects(false).setTrustOptions(new PemTrustOptions().addCertValue(certificate)));
    browser = WebClientSession.create(client);
    write(ALARM_SERVICE, create(ClientApplication.newBuilder().setId("grafana").addRedirectUrls(GRAFANA).addAllScopes(
        List.of("openid", "profile", "email")).build()), create(ClientApplication.newBuilder().setId("phone")
            .setPublic(
                true)
            .addRedirectUrls(PHONE).addScopes("openid").build()));
    secret = clients.renewSecret("grafana").await(TIMEOUT);
  }

  @AfterEach
  void stopProvider() throws TimeoutException {
    client.close();
    server.close().await(TIMEOUT);
  }

  private HttpRequest<Buffer> call(WebClient client, HttpMethod method, String url) {
    return client.requestAbs(method, SocketAddress.inetSocketAddress(server.actualPort(), "localhost"), url);
  }

  private HttpResponse<Buffer> get(String url) throws TimeoutException {
    return call(browser, HttpMethod.GET, url).send().await(TIMEOUT);
  }

  private Map<String, String> createRequest(String client, String redirectUrl) throws Exception {
    return new TreeMap<>(Map.of("client_id", client, "redirect_uri", redirectUrl, "response_type", "code", "scope",
        client.equals("phone") ? "openid" : "openid profile email", "state", "a b&c", "nonce", "n-1", "code_challenge",
        encode(MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.UTF_8))),
        "code_challenge_method", "S256"));
  }

  private String encode(byte[] bytes) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String toQuery(Map<String, String> parameters) {
    return parameters.entrySet().stream().map(parameter -> parameter.getKey() + "=" + URLEncoder.encode(parameter
        .getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
  }

  private HttpResponse<Buffer> authorize(Map<String, String> request) throws TimeoutException {
    return get(ISSUER + "/oauth2/authorize?" + toQuery(request));
  }

  private HttpResponse<Buffer> authorize(String name, String value) throws Exception {
    Map<String, String> request = createRequest("grafana", GRAFANA);
    request.put(name, value);
    return authorize(request);
  }

  private Map<String, String> parseQuery(String url) {
    return new QueryStringDecoder(url).parameters().entrySet().stream().collect(Collectors
        .toMap(Map.Entry::getKey, parameter -> parameter.getValue().getFirst()));
  }

  private String getFlowId(HttpResponse<Buffer> page) {
    assertThat(page.statusCode()).isEqualTo(303);
    assertThat(page.getHeader("Location")).startsWith(LOGIN_URL + "?flow=");
    return parseQuery(page.getHeader("Location")).get("flow");
  }

  private String completeFlow(String flow) throws TimeoutException {
    return answer(getFlow(flow), password("anne", PASSWORD)).getRedirectUrl();
  }

  private String completeSignIn(Map<String, String> request) throws TimeoutException {
    HttpResponse<Buffer> last = get(completeFlow(getFlowId(authorize(request))));
    assertThat(last.statusCode()).isEqualTo(303);
    return last.getHeader("Location");
  }

  private String createCode() throws Exception {
    return parseQuery(completeSignIn(createRequest("grafana", GRAFANA))).get("code");
  }

  private Map<String, String> exchangeCode(String code) {
    return new TreeMap<>(Map.of("grant_type", "authorization_code", "code", code, "redirect_uri", GRAFANA,
        "code_verifier", VERIFIER));
  }

  private HttpResponse<Buffer> exchangeCode(Map<String, String> form, String authorization) throws TimeoutException {
    HttpRequest<Buffer> request = call(client, HttpMethod.POST, ISSUER + "/oauth2/token");
    if (!authorization.isEmpty()) {
      request.putHeader("Authorization", authorization);
    }
    return request.sendForm(MultiMap.caseInsensitiveMultiMap().addAll(form)).await(TIMEOUT);
  }

  private String createBasicCredentials(String client, String clientSecret) {
    return new UsernamePasswordCredentials(client, clientSecret).toHttpAuthorization();
  }

  private JsonObject redeemCode(String code) throws TimeoutException {
    HttpResponse<Buffer> page = exchangeCode(exchangeCode(code), createBasicCredentials("grafana", secret));
    assertThat(page.statusCode()).as(page.bodyAsString()).isEqualTo(200);
    return page.bodyAsJsonObject();
  }

  private HttpResponse<Buffer> getUserInfo(String token) throws TimeoutException {
    return call(client, HttpMethod.GET, ISSUER + "/oauth2/userinfo")
        .bearerTokenAuthentication(token).send().await(TIMEOUT);
  }

  private void assertError(HttpResponse<Buffer> page, int status, String error) {
    assertThat(page.statusCode()).as(page.bodyAsString()).isEqualTo(status);
    assertThat(page.bodyAsJsonObject().getString("error")).isEqualTo(error);
  }

  private JsonObject verify(String token) throws TimeoutException {
    JWTAuthOptions options = new JWTAuthOptions().setJWTOptions(new JWTOptions().setIssuer(ISSUER).setIgnoreExpiration(
        true));
    listKeys().forEach(options::addJwk);
    return JWTAuth.create(vertx, options).authenticate(new TokenCredentials(token)).await(TIMEOUT).attributes()
        .getJsonObject("accessToken");
  }

  private List<JsonObject> listKeys() throws TimeoutException {
    return get(ISSUER + "/oauth2/jwks").bodyAsJsonObject().getJsonArray("keys").stream().map(JsonObject.class::cast)
        .toList();
  }

  private JsonObject readHeader(String token) {
    return new JsonObject(Buffer.buffer(Base64.getUrlDecoder().decode(token.substring(0, token.indexOf('.')))));
  }

  @Test
  void signsSomebodyInToAClientApplication() throws Exception {
    Map<String, String> parameters = parseQuery(completeSignIn(createRequest("grafana", GRAFANA)));
    assertThat(parameters).containsEntry("state", "a b&c").containsEntry("iss", ISSUER).containsOnlyKeys("code", "state",
        "iss");

    HttpResponse<Buffer> page = exchangeCode(exchangeCode(parameters.get("code")), createBasicCredentials("grafana", secret));
    JsonObject tokens = page.bodyAsJsonObject();
    JsonObject idToken = verify(tokens.getString("id_token"));

    assertThat(page.headers().get("Cache-Control")).isEqualTo("no-store");
    assertThat(tokens.fieldNames()).containsExactlyInAnyOrder("access_token", "id_token", "token_type", "expires_in",
        "scope");
    assertThat(idToken.getString("iss")).isEqualTo(ISSUER);
    assertThat(idToken.getString("aud")).isEqualTo("grafana");
    assertThat(idToken.getString("sub")).isEqualTo("anne");
    assertThat(idToken.getString("nonce")).isEqualTo("n-1");
    assertThat(readHeader(tokens.getString("id_token")).getString("alg")).isEqualTo("RS256");
    assertThat(readHeader(tokens.getString("access_token")).getString("alg")).isEqualTo("ES256");
    assertThat(idToken.getLong("auth_time")).isEqualTo(clock.instant().getEpochSecond());
    assertThat(getUserInfo(tokens.getString("access_token")).bodyAsJsonObject()).isEqualTo(new JsonObject().put("sub",
        "anne").put("preferred_username", "anne").put("email", "anne@example.com"));
  }

  @Test
  void leavesOutTheNonceThatARequestDoesNotHave() throws Exception {
    Map<String, String> request = createRequest("grafana", GRAFANA);
    request.remove("nonce");

    JsonObject idToken = verify(redeemCode(parseQuery(completeSignIn(request)).get("code")).getString("id_token"));

    assertThat(idToken.getString("sub")).isEqualTo("anne");
    assertThat(idToken.fieldNames()).doesNotContain("nonce");
  }

  @Test
  void signsSomebodyInWithoutAnyScope() throws Exception {
    Map<String, String> request = createRequest("grafana", GRAFANA);
    request.remove("scope");

    JsonObject tokens = redeemCode(parseQuery(completeSignIn(request)).get("code"));

    assertThat(tokens.fieldNames()).doesNotContain("id_token");
    assertThat(verify(tokens.getString("access_token")).fieldNames()).contains("client_id").doesNotContain("scope");
    assertThat(getUserInfo(tokens.getString("access_token")).bodyAsJsonObject()).isEqualTo(new JsonObject().put("sub",
        "anne"));
  }

  @Test
  void signsTokensThatFailOnceTheyAreChanged() throws Exception {
    String token = redeemCode(createCode()).getString("id_token");
    String[] parts = token.split("\\.");
    JsonObject claims = verify(token).put("sub", "admin");

    assertThat(catchThrowable(() -> verify(parts[0] + "." + encode(claims.toBuffer().getBytes()) + "." + parts[2])))
        .isNotNull();
  }

  @Test
  void signsSomebodyInToAPublicClientApplication() throws Exception {
    String redirectUrl = completeSignIn(createRequest("phone", PHONE));
    assertThat(redirectUrl).startsWith(PHONE + "&code=");
    Map<String, String> form = exchangeCode(parseQuery(redirectUrl).get("code"));
    form.put("client_id", "phone");
    form.put("redirect_uri", PHONE);

    JsonObject tokens = exchangeCode(form, "").bodyAsJsonObject();

    assertThat(getUserInfo(tokens.getString("access_token")).bodyAsJsonObject()).isEqualTo(new JsonObject().put("sub",
        "anne"));
  }

  @Test
  void takesTheSecretInTheFormToo() throws Exception {
    Map<String, String> form = exchangeCode(createCode());
    form.put("client_id", "grafana");
    form.put("client_secret", secret);

    assertThat(exchangeCode(form, "").statusCode()).isEqualTo(200);
  }

  @Test
  void givesNoIdTokenWithoutTheScope() throws Exception {
    Map<String, String> request = createRequest("grafana", GRAFANA);
    request.put("scope", "profile");

    assertThat(redeemCode(parseQuery(completeSignIn(request)).get("code")).fieldNames()).doesNotContain("id_token");
  }

  @Test
  void takesAnAuthorizationRequestAsAForm() throws Exception {
    assertThat(getFlowId(call(browser, HttpMethod.POST, ISSUER + "/oauth2/authorize").sendForm(MultiMap
        .caseInsensitiveMultiMap().addAll(createRequest("grafana", GRAFANA))).await(TIMEOUT))).isNotEmpty();
  }

  @Test
  void asksForNoPasswordWhileTheSessionLasts() throws Exception {
    completeSignIn(createRequest("grafana", GRAFANA));

    assertThat(authorize(createRequest("phone", PHONE)).getHeader("Location")).startsWith(PHONE + "&code=");
    assertThat(authorize("prompt", "none").getHeader("Location")).startsWith(GRAFANA + "?code=");
    assertThat(getFlowId(authorize("prompt", "login"))).isNotEmpty();
    sessions.endByAccount("anne").await(TIMEOUT);

    assertThat(getFlowId(authorize(createRequest("grafana", GRAFANA)))).isNotEmpty();
  }

  @Test
  void asksAgainAfterTheAgeThatTheClientApplicationAllows() throws Exception {
    completeSignIn(createRequest("grafana", GRAFANA));
    clock.add(Duration.ofMinutes(10));

    assertThat(authorize("max_age", "3600").getHeader("Location")).startsWith(GRAFANA + "?code=");
    assertThat(getFlowId(authorize("max_age", "60"))).isNotEmpty();
  }

  @Test
  void asksAgainWhenTheAccountIsDisabled() throws Exception {
    completeSignIn(createRequest("grafana", GRAFANA));

    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").setDisabled(true).build(), "disabled"));

    assertThat(getFlowId(authorize(createRequest("grafana", GRAFANA)))).isNotEmpty();
  }

  @Test
  void saysThatASilentSignInNeedsThePerson() throws Exception {
    assertThat(parseQuery(authorize("prompt", "none").getHeader("Location"))).containsEntry("error", "login_required")
        .containsEntry(
            "state", "a b&c")
        .containsEntry("iss", ISSUER);
  }

  @ParameterizedTest
  @CsvSource({ "response_type, token, unsupported_response_type", "response_type, '', invalid_request",
      "response_mode, fragment, invalid_request", "code_challenge, '', invalid_request",
      "code_challenge, short, invalid_request", "code_challenge_method, plain, invalid_request",
      "code_challenge_method, '', invalid_request", "scope, openid admin, invalid_scope", "prompt, none login,"
          + " invalid_request",
      "prompt, banana, invalid_request", "authorization_details, {, invalid_request",
      "max_age, soon, invalid_request", "request, eyJ9, request_not_supported",
      "request_uri, https://grafana.example.com/r, request_uri_not_supported" })
  void tellsTheClientApplicationWhatIsWrong(String name, String value, String error) throws Exception {
    HttpResponse<Buffer> page = authorize(name, value);

    assertThat(page.getHeader("Location")).startsWith(GRAFANA + "?");
    assertThat(parseQuery(page.getHeader("Location"))).containsEntry("error", error).containsEntry("state", "a b&c")
        .doesNotContainKey(
            "code");
  }

  @Test
  void refusesAScopeThatTheClientApplicationDoesNotHave() throws Exception {
    Map<String, String> request = createRequest("phone", PHONE);
    request.put("scope", "openid email");

    assertThat(parseQuery(authorize(request).getHeader("Location"))).containsEntry("error", "invalid_scope");
  }

  @Test
  void refusesAParameterThatIsGivenTwice() throws Exception {
    HttpResponse<Buffer> page = get(ISSUER + "/oauth2/authorize?" + toQuery(createRequest("grafana", GRAFANA)) + "&nonce=n-2");

    assertThat(parseQuery(page.getHeader("Location"))).containsEntry("error", "invalid_request");
  }

  @ParameterizedTest
  @ValueSource(strings = { "https://evil.example.com/", GRAFANA + "/", GRAFANA + "?x=1",
      "https://grafana.example.com/login", "" })
  void neverSendsABrowserToAnAddressThatIsNotRegistered(String redirectUrl) throws Exception {
    HttpResponse<Buffer> page = authorize("redirect_uri", redirectUrl);

    assertThat(page.statusCode()).isEqualTo(400);
    assertThat(page.getHeader("Location")).isNull();
  }

  @Test
  void showsNothingOfTheRequestOnItsPage() throws Exception {
    HttpResponse<Buffer> page = authorize("client_id", "<script>alert(1)</script>");

    assertThat(page.statusCode()).isEqualTo(400);
    assertThat(page.bodyAsString()).doesNotContain("alert");
    assertThat(page.headers().get("Content-Security-Policy")).startsWith("default-src 'none'");
  }

  @Test
  void finishesOnlyInTheBrowserThatStarted() throws Exception {
    String last = completeFlow(getFlowId(authorize(createRequest("grafana", GRAFANA))));

    HttpResponse<Buffer> response = call(client, HttpMethod.GET, last).send().await(TIMEOUT);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(get(last).getHeader("Location")).startsWith(GRAFANA + "?code=");
  }

  @Test
  void acceptsTheCompletionCodeOnlyOnce() throws Exception {
    String flow = getFlowId(authorize(createRequest("grafana", GRAFANA)));
    String last = completeFlow(flow);

    assertThat(get(ISSUER + "/oauth2/continue?flow=" + flow).statusCode()).isEqualTo(400);
    assertThat(get(ISSUER + "/oauth2/continue?flow=" + flow + "&completion_code=x").statusCode()).isEqualTo(
        400);
    assertThat(get(last).statusCode()).isEqualTo(303);
    assertThat(get(last).statusCode()).isEqualTo(400);
  }

  @Test
  void finishesTwoFlowsOfOneBrowser() throws Exception {
    String firstFlow = getFlowId(authorize(createRequest("grafana", GRAFANA)));
    String secondFlow = getFlowId(authorize(createRequest("phone", PHONE)));

    assertThat(get(completeFlow(firstFlow)).getHeader("Location")).startsWith(GRAFANA);
    assertThat(get(completeFlow(secondFlow)).getHeader("Location")).startsWith(PHONE);
  }

  @Test
  void keepsItsCookiesFromScriptsAndOtherSites() throws Exception {
    HttpResponse<Buffer> page = authorize(createRequest("grafana", GRAFANA));

    assertThat(page.headers().getAll("Set-Cookie")).singleElement().asString().startsWith("__Host-cloudeko-flow=")
        .contains("Path=/", "Secure", "HTTPOnly", "SameSite=Lax");
  }

  @Test
  void takesACodeOnce() throws Exception {
    String code = createCode();

    redeemCode(code);

    assertError(exchangeCode(exchangeCode(code), createBasicCredentials("grafana", secret)), 400, "invalid_grant");
  }

  @Test
  void revokesTheAccessTokenWhenItsCodeIsUsedAgain() throws Exception {
    String code = createCode();
    String accessToken = redeemCode(code).getString("access_token");
    String otherToken = redeemCode(parseQuery(authorize(createRequest("grafana", GRAFANA)).getHeader("Location")).get("code"))
        .getString(
            "access_token");

    assertError(exchangeCode(exchangeCode(code), createBasicCredentials("grafana", secret)), 400, "invalid_grant");

    assertError(getUserInfo(accessToken), 401, "invalid_token");
    assertThat(getUserInfo(otherToken).statusCode()).isEqualTo(200);
    assertError(exchangeCode(exchangeCode(code), createBasicCredentials("grafana", secret)), 400, "invalid_grant");
  }

  @Test
  void redeemsACodeOnceWhenTwoRequestsUseItAtTheSameTime() throws Exception {
    Secret code = new Secret(createCode());

    List<Optional<AuthorizationCodeEntity>> redeemedCodes = Future.all(codes.redeem(code), codes.redeem(code)).await(
        TIMEOUT).list();

    assertThat(redeemedCodes.stream().flatMap(Optional::stream)).hasSize(1);
    assertThat(codes.isAccessTokenValid(code.hash()).await(TIMEOUT)).isFalse();
  }

  @Test
  void keepsAnAccessTokenValidForAnHour() throws Exception {
    JsonObject tokens = redeemCode(createCode());
    assertThat(tokens.getInteger("expires_in")).isEqualTo(3600);

    clock.add(Duration.ofMinutes(59));
    authorize(createRequest("grafana", GRAFANA));
    assertThat(getUserInfo(tokens.getString("access_token")).statusCode()).isEqualTo(200);

    clock.add(Duration.ofMinutes(2));
    assertError(getUserInfo(tokens.getString("access_token")), 401, "invalid_token");
  }

  @Test
  void keepsTheAccessTokenWhenAnotherCodeIsWrong() throws Exception {
    String accessToken = redeemCode(createCode()).getString("access_token");

    assertError(exchangeCode(exchangeCode("made-up"), createBasicCredentials("grafana", secret)), 400, "invalid_grant");

    assertThat(getUserInfo(accessToken).statusCode()).isEqualTo(200);
  }

  @Test
  void takesACodeForAMinute() throws Exception {
    String code = createCode();

    clock.add(Duration.ofSeconds(61));

    assertError(exchangeCode(exchangeCode(code), createBasicCredentials("grafana", secret)), 400, "invalid_grant");
  }

  @Test
  void removesExpiredCodesWhenANewOneIsIssued() throws Exception {
    createCode();
    clock.add(Duration.ofSeconds(61));

    authorize(createRequest("grafana", GRAFANA));

    AuthorizationCodeBackend codeBackend = new AuthorizationCodeBackend(database);
    assertThat(codeBackend.list(codeBackend.query()).await(TIMEOUT)).hasSize(1);
  }

  @ParameterizedTest
  @CsvSource({ "code, x, invalid_grant", "redirect_uri, https://grafana.example.com/, invalid_grant",
      "code_verifier, another-verifier-of-forty-three-characters-xx, invalid_grant", "code_verifier, '', invalid_grant",
      "code_verifier, short, invalid_request", "code, '', invalid_request", "redirect_uri, '', invalid_grant",
      "grant_type, refresh_token, unsupported_grant_type", "grant_type, '', invalid_request" })
  void refusesAnExchangeThatDoesNotFit(String name, String value, String error) throws Exception {
    Map<String, String> form = exchangeCode(createCode());
    form.put(name, value);

    assertError(exchangeCode(form, createBasicCredentials("grafana", secret)), 400, error);
  }

  @Test
  void takesACodeOnlyFromItsClientApplication() throws Exception {
    Map<String, String> form = exchangeCode(createCode());
    form.put("client_id", "phone");

    assertError(exchangeCode(form, ""), 400, "invalid_grant");
  }

  @Test
  void needsTheSecretOfTheClientApplication() throws Exception {
    Map<String, String> form = exchangeCode(createCode());

    assertError(exchangeCode(form, createBasicCredentials("grafana", "wrong")), 401, "invalid_client");
    assertError(exchangeCode(form, createBasicCredentials("nobody", "wrong")), 401, "invalid_client");
    assertError(exchangeCode(form, createBasicCredentials("phone", "wrong")), 401, "invalid_client");
    assertError(exchangeCode(form, "Basic %"), 401, "invalid_client");
    assertError(exchangeCode(form, "Bearer x"), 401, "invalid_client");
    assertError(exchangeCode(form, ""), 401, "invalid_client");
    form.put("client_id", "grafana");
    assertError(exchangeCode(form, ""), 401, "invalid_client");
    form.put("client_secret", secret);
    assertError(exchangeCode(form, createBasicCredentials("grafana", secret)), 400, "invalid_request");
  }

  @Test
  void endsWithTheSession() throws Exception {
    String accessToken = redeemCode(createCode()).getString("access_token");
    String code = parseQuery(authorize(createRequest("grafana", GRAFANA)).getHeader("Location")).get("code");
    assertThat(getUserInfo(accessToken).statusCode()).isEqualTo(200);

    sessions.endByAccount("anne").await(TIMEOUT);

    assertError(exchangeCode(exchangeCode(code), createBasicCredentials("grafana", secret)), 400, "invalid_grant");
    assertError(getUserInfo(accessToken), 401, "invalid_token");
  }

  @Test
  void givesAnAccessTokenThatReadsNoRecords() throws Exception {
    String accessToken = redeemCode(createCode()).getString("access_token");

    assertFailure(catchThrowable(() -> accessTokens.authenticate(new TokenCredentials(accessToken)).await(TIMEOUT)),
        GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void tellsAProfileOnlyToTheTokenOfAClientApplication() throws Exception {
    Tokens ownTokens = signIn("anne");

    HttpResponse<Buffer> page = getUserInfo(ownTokens.getAccessToken());

    assertError(page, 401, "invalid_token");
    assertThat(page.headers().get("WWW-Authenticate")).startsWith("Bearer");
    assertError(getUserInfo(redeemCode(createCode()).getString("id_token")), 401, "invalid_token");
  }

  @Test
  void asksForATokenWhenTheProfileIsReadWithoutOne() throws Exception {
    HttpResponse<Buffer> page = call(client, HttpMethod.GET, ISSUER + "/oauth2/userinfo").send().await(TIMEOUT);

    assertThat(page.statusCode()).isEqualTo(401);
    assertThat(page.getHeader("WWW-Authenticate")).isEqualTo("Bearer");
    assertError(call(client, HttpMethod.GET, ISSUER + "/oauth2/userinfo").putHeader("Authorization", "Basic x").send()
        .await(TIMEOUT), 400, "invalid_request");
  }

  @Test
  void refusesAFormFieldWithTwoValues() throws Exception {
    String code = createCode();
    MultiMap form = MultiMap.caseInsensitiveMultiMap().addAll(exchangeCode(code)).add("code_verifier", VERIFIER + "-2");

    HttpResponse<Buffer> page = call(client, HttpMethod.POST, ISSUER + "/oauth2/token")
        .putHeader("Authorization", createBasicCredentials(
            "grafana", secret))
        .sendForm(form).await(TIMEOUT);

    assertError(page, 400, "invalid_request");
    assertThat(redeemCode(code).fieldNames()).contains("access_token");
  }

  @ParameterizedTest
  @ValueSource(strings = { "javascript:/x", "https://grafana.example.com/login?code=1",
      "https://grafana.example.com/login?state=1", "https://grafana.example.com/login#top", "/login", "mailto:a@b.cz" })
  void savesNoRedirectUrlThatASignInCannotUse(String url) {
    ClientApplication application = ClientApplication.newBuilder().setId("wiki").addRedirectUrls(url).build();

    assertFailure(catchThrowable(() -> write(ALARM_SERVICE, create(application))), GrpcStatus.INVALID_ARGUMENT, "'" + url
        + "'");
  }

  @Test
  void describesItself() throws Exception {
    JsonObject document = get(ISSUER + "/.well-known/openid-configuration").bodyAsJsonObject();

    assertThat(document).isEqualTo(new JsonObject().put("issuer", ISSUER).put("authorization_endpoint", ISSUER
        + "/oauth2/authorize").put("token_endpoint", ISSUER + "/oauth2/token").put("userinfo_endpoint", ISSUER
            + "/oauth2/userinfo")
        .put("jwks_uri", ISSUER + "/oauth2/jwks").put("scopes_supported", JsonArray.of("openid",
            "profile", "email"))
        .put("response_types_supported", JsonArray.of("code")).put("response_modes_supported",
            JsonArray.of("query"))
        .put("grant_types_supported", JsonArray.of("authorization_code")).put(
            "subject_types_supported", JsonArray.of("public"))
        .put("id_token_signing_alg_values_supported",
            JsonArray.of("RS256"))
        .put("token_endpoint_auth_methods_supported", JsonArray.of(
            "client_secret_basic", "client_secret_post", "none"))
        .put(
            "code_challenge_methods_supported", JsonArray.of("S256"))
        .put("claims_supported",
            JsonArray.of("sub", "sid", "auth_time", "nonce", "name", "preferred_username",
                "email"))
        .put("authorization_response_iss_parameter_supported", true).put(
            "request_uri_parameter_supported", false));
  }

  @Test
  void publishesTheKeysOfEveryToken() throws Exception {
    JsonObject tokens = redeemCode(createCode());

    assertThat(listKeys()).extracting(key -> key.getString("alg")).containsExactlyInAnyOrder("ES256", "RS256");
    assertThat(listKeys()).extracting(key -> key.getString("kid")).containsExactlyInAnyOrder(readHeader(tokens.getString(
        "access_token")).getString("kid"), readHeader(tokens.getString("id_token")).getString("kid"));
    assertThat(listKeys()).allSatisfy(key -> assertThat(key.fieldNames()).doesNotContain("d", "p", "q"));
  }

  @Test
  void letsAPublicClientApplicationInABrowserExchangeItsCode() throws Exception {
    HttpResponse<Buffer> page = call(browser, HttpMethod.OPTIONS, ISSUER + "/oauth2/token").putHeader("Origin",
        "https://app.example.com").putHeader("Access-Control-Request-Method", "POST").send().await(TIMEOUT);

    assertThat(page.headers().get("Access-Control-Allow-Origin")).isEqualTo("*");
    assertThat(page.headers().contains("Access-Control-Allow-Credentials")).isFalse();
  }

  @Test
  void bringsABrowserFromAProviderBackToTheLoginPage() throws Exception {
    String flow = getFlowId(authorize(createRequest("grafana", GRAFANA)));
    String state = parseQuery(getFlow(flow).getChallengesList().stream().filter(challenge -> !challenge
        .getProviderUrl().isEmpty()).findFirst().orElseThrow().getProviderUrl()).get("state");

    HttpResponse<Buffer> page = get(ISSUER + "/callback/acme?code=c-1&state=" + state);
    HttpResponse<Buffer> response = get(ISSUER + "/callback/acme?error=access_denied&state=" + state);

    assertThat(page.getHeader("Location")).startsWith(LOGIN_URL);
    assertThat(parseQuery(page.getHeader("Location")))
        .isEqualTo(Map.of("flow", flow, "provider", "acme", "code", "c-1", "state",
            state));
    assertThat(parseQuery(response.getHeader("Location"))).isEqualTo(Map.of("flow", flow, "provider", "acme", "error",
        "access_denied"));
    assertThat(get(ISSUER + "/callback/acme?code=c-1&state=x").statusCode()).isEqualTo(400);
  }
}
