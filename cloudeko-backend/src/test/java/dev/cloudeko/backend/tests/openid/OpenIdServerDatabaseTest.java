package dev.cloudeko.backend.tests.openid;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.backend.account.internal.SecretCipher;
import dev.cloudeko.backend.openid.impl.AuthorizationCodeServiceImpl;
import dev.cloudeko.backend.openid.impl.ClientApplicationServiceImpl;
import dev.cloudeko.backend.openid.impl.DeviceAuthorizationServiceImpl;
import dev.cloudeko.backend.openid.impl.OpenIdProvider;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.signin.impl.TokenServiceImpl;
import dev.cloudeko.backend.tests.signin.FlowDatabaseTest;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.pkitesting.CertificateBuilder;
import io.netty.pkitesting.X509Bundle;
import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerOptions;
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
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

public abstract class OpenIdServerDatabaseTest extends FlowDatabaseTest {

  protected static final String LOGIN_URL = "https://console.example.com/login";

  protected ClientApplicationService clients;
  protected AuthorizationCodeService codes;
  protected WebClient client;
  protected WebClientSession browser;
  private HttpServer server;

  @BeforeEach
  void startProvider() throws Exception {
    X509Bundle bundle = new CertificateBuilder().subject("CN=plant.example.com").addSanDnsName("plant.example.com")
        .setIsCertificateAuthority(true).buildSelfSigned();
    Buffer certificate = Buffer.buffer(bundle.getCertificatePathPEM());
    Buffer key = Buffer.buffer(bundle.getPrivateKeyPEM());
    clients = new ClientApplicationServiceImpl(database);
    codes = new AuthorizationCodeServiceImpl(database, clock, ISSUER);
    OpenIdProvider provider = new OpenIdProvider(signIns, backend.accounts, sessions, accessTokens, iam.getKeyClient(),
        new TokenServiceImpl(iam.getKeyClient(), clock, ISSUER), clients, codes, new DeviceAuthorizationServiceImpl(database,
            sessions, new SecretCipher(rootKey), clock, ISSUER),
        clock, ISSUER, LOGIN_URL);
    server = vertx.createHttpServer(new HttpServerOptions().setSsl(true).setKeyCertOptions(new PemKeyCertOptions()
        .addCertValue(certificate).addKeyValue(key))).requestHandler(provider.createRouter(vertx)).listen(0).await(TIMEOUT);
    client = WebClient.create(vertx, new WebClientOptions().setFollowRedirects(false).setTrustOptions(new PemTrustOptions()
        .addCertValue(certificate)));
    browser = WebClientSession.create(client);
  }

  @AfterEach
  void stopProvider() throws TimeoutException {
    client.close();
    server.close().await(TIMEOUT);
  }

  protected HttpRequest<Buffer> call(WebClient client, HttpMethod method, String url) {
    return client.requestAbs(method, SocketAddress.inetSocketAddress(server.actualPort(), "localhost"), url);
  }

  protected HttpResponse<Buffer> get(String url) throws TimeoutException {
    return call(browser, HttpMethod.GET, url).send().await(TIMEOUT);
  }

  protected Map<String, String> parseQuery(String url) {
    return new QueryStringDecoder(url).parameters().entrySet().stream().collect(Collectors
        .toMap(Map.Entry::getKey, parameter -> parameter.getValue().getFirst()));
  }

  protected String getFlowId(HttpResponse<Buffer> page) {
    assertThat(page.statusCode()).isEqualTo(303);
    assertThat(page.getHeader("Location")).startsWith(LOGIN_URL + "?flow=");
    return parseQuery(page.getHeader("Location")).get("flow");
  }

  protected String completeFlow(String flow) throws TimeoutException {
    return answer(getFlow(flow), password("anne", PASSWORD)).getRedirectUrl();
  }

  protected String createBasicCredentials(String client, String clientSecret) {
    return new UsernamePasswordCredentials(client, clientSecret).toHttpAuthorization();
  }

  protected HttpResponse<Buffer> sendForm(String path, Map<String, String> form, String authorization)
      throws TimeoutException {
    HttpRequest<Buffer> request = call(client, HttpMethod.POST, ISSUER + path);
    if (!authorization.isEmpty()) {
      request.putHeader("Authorization", authorization);
    }
    return request.sendForm(MultiMap.caseInsensitiveMultiMap().addAll(form)).await(TIMEOUT);
  }

  protected HttpResponse<Buffer> getUserInfo(String token) throws TimeoutException {
    return call(client, HttpMethod.GET, ISSUER + "/oauth2/userinfo")
        .bearerTokenAuthentication(token).send().await(TIMEOUT);
  }

  protected void assertError(HttpResponse<Buffer> page, int status, String error) {
    assertThat(page.statusCode()).as(page.bodyAsString()).isEqualTo(status);
    assertThat(page.bodyAsJsonObject().getString("error")).isEqualTo(error);
  }

  protected JsonObject verify(String token) throws TimeoutException {
    JWTAuthOptions options = new JWTAuthOptions().setJWTOptions(new JWTOptions().setIssuer(ISSUER).setIgnoreExpiration(
        true));
    listKeys().forEach(options::addJwk);
    return JWTAuth.create(vertx, options).authenticate(new TokenCredentials(token)).await(TIMEOUT).attributes()
        .getJsonObject("accessToken");
  }

  protected List<JsonObject> listKeys() throws TimeoutException {
    return get(ISSUER + "/oauth2/jwks").bodyAsJsonObject().getJsonArray("keys").stream().map(JsonObject.class::cast)
        .toList();
  }

  protected JsonObject readHeader(String token) {
    return new JsonObject(Buffer.buffer(Base64.getUrlDecoder().decode(token.substring(0, token.indexOf('.')))));
  }
}
