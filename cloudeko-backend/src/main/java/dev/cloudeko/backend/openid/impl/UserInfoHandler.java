package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.token.BearerAccessToken;
import dev.cloudeko.backend.account.internal.Account;

import dev.cloudeko.backend.account.internal.AccountService;
import io.vertx.core.Future;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import java.util.List;

class UserInfoHandler extends EndpointHandler {

  private final ClientTokenService tokens;
  private final AccountService accounts;

  UserInfoHandler(ClientTokenService tokens, AccountService accounts) {
    this.tokens = tokens;
    this.accounts = accounts;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    return tokens.authenticate(readToken(context))
        .compose(claims -> accounts.get(claims.getString("sub")).map(account -> toBody(account, List.of(claims.getString(
            "scope", "").split(" ")))))
        .compose(body -> context.response().putHeader(HttpHeaders.CONTENT_TYPE, "application/json").end(body
            .toBuffer()));
  }

  private String readToken(RoutingContext context) {
    try {
      return BearerAccessToken.parse(context.request().getHeader(HttpHeaders.AUTHORIZATION)).getValue();
    } catch (ParseException failure) {
      throw new OAuthException(failure);
    }
  }

  private JsonObject toBody(Account account, List<String> scopes) {
    JsonObject body = new JsonObject().put("sub", account.id());
    if (scopes.contains("profile")) {
      body.put("preferred_username", account.username());
      if (!account.displayName().isEmpty()) {
        body.put("name", account.displayName());
      }
    }
    if (scopes.contains("email") && !account.email().isEmpty()) {
      body.put("email", account.email());
    }
    return body;
  }
}
