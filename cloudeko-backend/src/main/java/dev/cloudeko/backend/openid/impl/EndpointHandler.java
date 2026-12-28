package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.ErrorObject;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.token.BearerTokenError;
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
  private static final String PAGE = """
      <!doctype html>
      <html lang="en">
      <meta charset="utf-8">
      <meta name="viewport" content="width=device-width">
      <title>Sign-in stopped</title>
      <h1>Sign-in stopped</h1>
      <p>%s</p>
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
      case ErrorPageException page -> sendPage(response, HttpResponseStatus.BAD_REQUEST, page.getMessage());
      default -> {
        LOGGER.log(Level.ERROR, "A request failed.", failure);
        sendPage(response, HttpResponseStatus.INTERNAL_SERVER_ERROR, "The sign-in service failed. Try again later.");
      }
    }
  }

  private void sendPage(HttpServerResponse response, HttpResponseStatus status, String message) {
    response.setStatusCode(status.code()).putHeader(HttpHeaders.CONTENT_TYPE, "text/html; charset=utf-8").putHeader(
        "Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'").end(PAGE.formatted(message));
  }
}
