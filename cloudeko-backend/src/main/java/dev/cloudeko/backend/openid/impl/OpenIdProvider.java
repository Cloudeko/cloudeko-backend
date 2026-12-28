package dev.cloudeko.backend.openid.impl;

import dev.cloudeko.backend.access.internal.KeyClient;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.SignInService;
import dev.cloudeko.backend.signin.internal.TokenService;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.handler.BodyHandler;
import io.vertx.ext.web.handler.CorsHandler;
import java.net.URI;
import java.time.InstantSource;
import java.util.List;

public class OpenIdProvider {

  private static final long MAX_BODY_BYTES = 64L * 1024;

  private final SignInService signIns;
  private final AccountService accounts;
  private final SessionService sessions;
  private final AccessTokenService accessTokens;
  private final KeyClient keys;
  private final TokenService tokens;
  private final ClientApplicationService clients;
  private final AuthorizationCodeService codes;
  private final InstantSource clock;
  private final String issuer;
  private final String loginUrl;

  public OpenIdProvider(SignInService signIns, AccountService accounts, SessionService sessions,
      AccessTokenService accessTokens,
      KeyClient keys, TokenService tokens, ClientApplicationService clients, AuthorizationCodeService codes,
      InstantSource clock,
      String issuer, String loginUrl) {
    this.signIns = signIns;
    this.accounts = accounts;
    this.sessions = sessions;
    this.accessTokens = accessTokens;
    this.keys = keys;
    this.tokens = tokens;
    this.clients = clients;
    this.codes = codes;
    this.clock = clock;
    this.issuer = issuer;
    this.loginUrl = loginUrl;
  }

  public Router createRouter(Vertx vertx) {
    ClientTokenService clientTokens = new ClientTokenService(tokens, accessTokens, codes, clock, issuer);
    BodyHandler form = BodyHandler.create(false).setBodyLimit(MAX_BODY_BYTES);
    String path = URI.create(issuer).getRawPath();
    Router router = Router.router(vertx);
    for (String publicPath : List.of("/oauth2/token", "/oauth2/userinfo", "/oauth2/jwks",
        "/.well-known/openid-configuration")) {
      router.route(path + publicPath).handler(CorsHandler.create().allowedMethod(HttpMethod.GET).allowedMethod(
          HttpMethod.POST).allowedHeader("authorization").allowedHeader("content-type"));
    }
    router.route(path + "/oauth2/authorize").method(HttpMethod.GET).method(HttpMethod.POST).handler(form).handler(
        new AuthorizeHandler(clients, signIns, sessions, accessTokens, codes, clock, issuer, loginUrl));
    router.get(path + "/oauth2/continue").handler(new ContinueHandler(signIns, sessions, codes));
    router.post(path + "/oauth2/token").handler(form).handler(new TokenHandler(clients, codes, accessTokens,
        clientTokens));
    router.route(path + "/oauth2/userinfo").method(HttpMethod.GET).method(HttpMethod.POST).handler(new UserInfoHandler(
        clientTokens, accounts));
    router.get(path + "/oauth2/jwks").handler(new KeysHandler(keys));
    router.get(path + "/.well-known/openid-configuration").handler(new DiscoveryHandler(issuer));
    router.get(path + "/callback/:provider").handler(new CallbackHandler(signIns, loginUrl));
    return router;
  }
}
