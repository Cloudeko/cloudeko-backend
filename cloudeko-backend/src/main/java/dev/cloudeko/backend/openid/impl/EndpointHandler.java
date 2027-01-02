package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.ErrorObject;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.Scope;
import com.nimbusds.oauth2.sdk.token.BearerTokenError;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.MultiMap;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import java.lang.System.Logger.Level;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

abstract class EndpointHandler implements Handler<RoutingContext> {

  private static final System.Logger LOGGER = System.getLogger(EndpointHandler.class.getName());
  private static final String STOPPED = "Sign-in stopped";
  private static final String PAGE = """
      <!doctype html>
      <html lang="en">
      <meta charset="utf-8">
      <meta name="viewport" content="width=device-width">
      <title>%1$s</title>
      <style nonce="%3$s">
        :root { color-scheme: light dark; font: 1.0625rem/1.5 system-ui, sans-serif; }
        body { max-width: 24rem; margin: 15vh auto; padding: 0 1.5rem; }
        h1 { font-size: 1.5rem; line-height: 1.25; }
        strong { display: block; font: 600 1.75rem ui-monospace, monospace; letter-spacing: 0.08em; }
        input, button { box-sizing: border-box; width: 100%%; margin-top: 0.75rem; padding: 0.7rem; font: inherit; }
        input { letter-spacing: 0.08em; text-transform: uppercase; }
      </style>
      <h1>%1$s</h1>
      %2$s
      </html>
      """;

  @Override
  public void handle(RoutingContext context) {
    context.response().putHeader(HttpHeaders.CACHE_CONTROL, "no-store").putHeader("Referrer-Policy", "no-referrer");
    Future.succeededFuture().compose(_ -> respond(context)).onFailure(failure -> fail(context.response(), failure));
  }

  protected abstract Future<Void> respond(RoutingContext context);

  protected Future<Void> redirect(RoutingContext context, String url) {
    return context.response().setStatusCode(HttpResponseStatus.SEE_OTHER.code()).putHeader(HttpHeaders.LOCATION, url)
        .end();
  }

  protected Map<String, List<String>> readParameters(RoutingContext context) {
    MultiMap parameters = context.request().params();
    return parameters.names().stream().collect(Collectors.toMap(Function.identity(), parameters::getAll));
  }

  protected String readParameter(RoutingContext context, String name) {
    if (context.request().params().getAll(name).size() > 1) {
      throw new OAuthException(OAuth2Error.INVALID_REQUEST.setDescription("Parameter '" + name + "' is given twice."));
    }
    return context.request().params().contains(name) ? context.request().getParam(name) : "";
  }

  private void fail(HttpServerResponse response, Throwable failure) {
    switch (failure) {
      case OAuthException oauth -> {
        ErrorObject error = oauth.getError();
        if (error.getHTTPStatusCode() == HttpResponseStatus.UNAUTHORIZED.code()) {
          response.putHeader("WWW-Authenticate", error instanceof BearerTokenError bearer
              ? bearer.toWWWAuthenticateHeader()
              : "Basic realm=\"cloudeko-backend\"");
        }
        response.setStatusCode(error.getHTTPStatusCode()).putHeader(HttpHeaders.CONTENT_TYPE, "application/json").end(
            new JsonObject(error.toJSONObject()).toBuffer());
      }
      case ErrorPageException page -> sendPage(response, HttpResponseStatus.BAD_REQUEST, STOPPED, "<p>" + page
          .getMessage() + "</p>");
      default -> {
        LOGGER.log(Level.ERROR, "A request failed.", failure);
        sendPage(response, HttpResponseStatus.INTERNAL_SERVER_ERROR, STOPPED, "<p>The sign-in service failed. Try again"
            + " later.</p>");
      }
    }
  }

  /**
   * Sends a page of the backend. The title and the content are HTML, so text from outside must be escaped.
   */
  protected Future<Void> sendPage(HttpServerResponse response, HttpResponseStatus status, String title, String content) {
    String nonce = Secret.create().value();
    return response.setStatusCode(status.code())
        .putHeader(HttpHeaders.CONTENT_TYPE, "text/html; charset=utf-8")
        .putHeader("Content-Security-Policy", "default-src 'none'; style-src 'nonce-" + nonce
            + "'; frame-ancestors 'none'; base-uri 'none'")
        .end(PAGE.formatted(title, content, nonce));
  }

  protected String checkScope(Scope scope, ClientApplicationEntity client) {
    if (scope == null) {
      return "";
    }
    if (!client.getScopesList().containsAll(scope.toStringList())) {
      throw new OAuthException(OAuth2Error.INVALID_SCOPE.setDescription("The client application is not allowed to request"
          + " one of the scopes."));
    }
    return scope.toString();
  }
}
