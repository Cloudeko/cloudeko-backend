package dev.cloudeko.backend.openid.impl;

import dev.cloudeko.backend.account.internal.Secret;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.CookieSameSite;
import io.vertx.ext.web.RoutingContext;
import java.time.Duration;
import java.util.Optional;

record BrowserCookies(RoutingContext context) {

  static final String FLOW = "__Host-cloudeko-flow";
  static final String SESSION = "__Host-cloudeko-session";

  Optional<Secret> find(String cookie) {
    return Optional.ofNullable(context.request().getCookie(cookie)).map(httpCookie -> new Secret(httpCookie.getValue()));
  }

  void add(String cookie, Secret secret, Duration lifetime) {
    context.response().addCookie(Cookie.cookie(cookie, secret.value()).setPath("/").setSecure(true).setHttpOnly(true)
        .setSameSite(CookieSameSite.LAX).setMaxAge(lifetime.toSeconds()));
  }
}
