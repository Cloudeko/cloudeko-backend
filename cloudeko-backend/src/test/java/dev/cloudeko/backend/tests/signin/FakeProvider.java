package dev.cloudeko.backend.tests.signin;

import io.vertx.core.Future;
import io.vertx.core.MultiMap;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.oauth2.OAuth2Auth;
import io.vertx.ext.auth.oauth2.OAuth2Options;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

class FakeProvider {

  private final Vertx vertx;
  private final Map<String, Grant> grantsByCode = new ConcurrentHashMap<>();
  private final Map<String, String> subjectsByToken = new ConcurrentHashMap<>();
  private HttpServer server;

  FakeProvider(Vertx vertx) {
    this.vertx = vertx;
  }

  Future<Void> start() {
    return vertx.createHttpServer().requestHandler(this::handle).listen(0, "localhost").onSuccess(
        httpServer -> server = httpServer).mapEmpty();
  }

  OAuth2Auth client() {
    return OAuth2Auth.create(vertx, new OAuth2Options().setSite("http://localhost:" + server.actualPort())
        .setAuthorizationPath("/authorize").setTokenPath("/token").setUserInfoPath("/userinfo").setClientId("backend")
        .setClientSecret("secret"));
  }

  Callback signIn(String url, String subject) {
    MultiMap parameters = parse(URI.create(url).getRawQuery());
    String code = UUID.randomUUID().toString();
    grantsByCode.put(code, new Grant(subject, parameters.get("code_challenge")));
    return new Callback(code, parameters.get("state"));
  }

  private void handle(HttpServerRequest request) {
    switch (request.path()) {
      case "/token" -> request.body().onSuccess(body -> issueToken(request, parse(body.toString())));
      case "/userinfo" -> {
        String subject = subjectsByToken.get(request.getHeader("Authorization").substring("Bearer ".length()));
        respond(request, 200, new JsonObject().put("id", subject).put("email", subject + "@example.com"));
      }
      default -> request.response().setStatusCode(404).end();
    }
  }

  private void issueToken(HttpServerRequest request, MultiMap form) {
    Grant grant = grantsByCode.remove(form.get("code"));
    if (grant == null || !grant.challenge().equals(createChallenge(form.get("code_verifier")))) {
      respond(request, 400, new JsonObject().put("error", "invalid_grant"));
      return;
    }
    String token = UUID.randomUUID().toString();
    subjectsByToken.put(token, grant.subject());
    respond(request, 200, new JsonObject().put("access_token", token).put("token_type", "Bearer").put("expires_in",
        3600));
  }

  private void respond(HttpServerRequest request, int status, JsonObject body) {
    request.response().setStatusCode(status).putHeader("Content-Type", "application/json").end(body.encode());
  }

  private String createChallenge(String verifier) {
    try {
      return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier
          .getBytes(StandardCharsets.US_ASCII)));
    } catch (NoSuchAlgorithmException failure) {
      throw new IllegalStateException("The JDK has no SHA-256.", failure);
    }
  }

  private MultiMap parse(String form) {
    MultiMap parameters = MultiMap.caseInsensitiveMultiMap();
    for (String parameter : form.split("&")) {
      int equals = parameter.indexOf('=');
      parameters.add(parameter.substring(0, equals), URLDecoder.decode(parameter.substring(equals + 1),
          StandardCharsets.UTF_8));
    }
    return parameters;
  }

  record Callback(String code, String state) {
  }

  private record Grant(String subject, String challenge) {
  }
}
