package dev.cloudeko.backend.openid.impl;

import dev.cloudeko.backend.account.internal.Secret;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.CookieSameSite;
import io.vertx.ext.web.RoutingContext;
import java.time.Duration;
import java.util.Optional;

record BrowserCookies(RoutingContext context) {

  private static final Duration FLOW_LIFETIME = Duration.ofHours(1);

  static final String FLOW = "__Host-cloudeko-flow";
  static final String SESSION = "__Host-cloudeko-session";

  Optional<Secret> find(String cookie) {
    return Optional.ofNullable(context.request().getCookie(cookie)).map(httpCookie -> new Secret(httpCookie.getValue()));
  }

  void add(String cookie, Secret secret, Duration lifetime) {
    context.response().addCookie(Cookie.cookie(cookie, secret.value()).setPath("/").setSecure(true).setHttpOnly(true)
        .setSameSite(CookieSameSite.LAX).setMaxAge(lifetime.toSeconds()));
  }

  /**
   * Returns the secret that ties a sign-in to this browser. The browser keeps one secret for all its sign-ins, so that
   * two of them can be in progress at the same time.
   */
  Secret renewFlowSecret() {
    Secret secret = find(FLOW).orElseGet(Secret::create);
    add(FLOW, secret, FLOW_LIFETIME);
    return secret;
  }
}
