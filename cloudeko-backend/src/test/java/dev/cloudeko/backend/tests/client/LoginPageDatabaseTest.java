package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.client.Flow;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.handler.codec.http.cookie.ClientCookieDecoder;
import io.netty.handler.codec.http.cookie.ClientCookieEncoder;
import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import io.vertx.ext.auth.authentication.UsernamePasswordCredentials;
import io.vertx.ext.web.client.HttpResponse;
import io.vertx.ext.web.client.WebClient;
import io.vertx.ext.web.client.WebClientOptions;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.junit.jupiter.api.Test;

public abstract class LoginPageDatabaseTest extends ClientDatabaseTest {

  private static final String REDIRECT_URL = "https://grafana.example.com/login";
  private static final String VERIFIER = "a-verifier-of-forty-three-characters-or-more";

  @Override
  protected String listenAddress() {
    try (ServerSocket socket = new ServerSocket(0)) {
      return "127.0.0.1:" + socket.getLocalPort();
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
  }

  private String getParameter(String url, String name) {
    return new QueryStringDecoder(url).parameters().get(name).getFirst();
  }

  @Test
  void signsSomebodyInToAnotherApplication() throws Exception {
    createAccount("anne");
    backend.clientApplications().create(ClientApplication.newBuilder().setId("grafana").setDisplayName("Grafana")
        .addRedirectUrls(REDIRECT_URL).addScopes("openid").build()).save().await(TIMEOUT);
    String clientSecret = backend.clientApplication("grafana").renewSecret().await(TIMEOUT);
    String issuer = options.getIdentity().getIssuer();
    WebClient client = WebClient.create(vertx, new WebClientOptions().setFollowRedirects(false));
    String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256")
        .digest(VERIFIER.getBytes(StandardCharsets.UTF_8)));

    HttpResponse<Buffer> login = client.getAbs(issuer + "/oauth2/authorize").addQueryParam("response_type", "code")
        .addQueryParam("client_id", "grafana").addQueryParam("scope", "openid").addQueryParam("state", "s")
        .addQueryParam("code_challenge_method", "S256").addQueryParam("code_challenge", challenge).addQueryParam(
            "redirect_uri", REDIRECT_URL)
        .send().await(TIMEOUT);
    String cookie = ClientCookieEncoder.STRICT.encode(ClientCookieDecoder.STRICT.decode(login.cookies().getFirst()));
    Flow flow = connection.authentication().flow(getParameter(login.getHeader("Location"), "flow")).get().await(TIMEOUT);
    Flow complete = flow.password("anne", PASSWORD).await(TIMEOUT);
    HttpResponse<Buffer> last = client.getAbs(complete.getRedirectUrl()).putHeader("Cookie", cookie).send().await(
        TIMEOUT);
    MultiMap form = MultiMap.caseInsensitiveMultiMap().add("grant_type", "authorization_code").add("code_verifier",
        VERIFIER).add("code", getParameter(last.getHeader("Location"), "code")).add("redirect_uri", REDIRECT_URL);
    HttpResponse<Buffer> tokens = client.postAbs(issuer + "/oauth2/token").authentication(
        new UsernamePasswordCredentials("grafana", clientSecret)).sendForm(form).await(TIMEOUT);

    assertThat(flow.getClientName()).isEqualTo("Grafana");
    assertThat(complete.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(connection.asSubject(complete.getTokens().getAccessToken()).getSubject().await(TIMEOUT).getAccount())
        .isEqualTo("anne");
    assertThat(last.getHeader("Location")).startsWith(REDIRECT_URL + "?").contains("state=s");
    assertThat(tokens.bodyAsJsonObject().getString("id_token")).as(tokens.bodyAsString()).isNotEmpty();
  }
}
