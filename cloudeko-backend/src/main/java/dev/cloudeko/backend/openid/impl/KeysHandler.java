package dev.cloudeko.backend.openid.impl;

import dev.cloudeko.backend.access.internal.KeyClient;
import io.vertx.core.Future;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

class KeysHandler extends EndpointHandler {

  private final KeyClient client;

  KeysHandler(KeyClient client) {
    this.client = client;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    return client.listPublicKeys().compose(keys -> context.response()
        .putHeader(HttpHeaders.CACHE_CONTROL, "public, max-age=300")
        .putHeader(HttpHeaders.CONTENT_TYPE, "application/json")
        .end(new JsonObject().put("keys", new JsonArray(keys)).toBuffer()));
  }

}
