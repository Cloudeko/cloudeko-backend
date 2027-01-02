package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.Scope;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.openid.internal.DeviceAuthorizationService;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

class DeviceAuthorizationHandler extends ClientHandler {

  private final DeviceAuthorizationService devices;

  DeviceAuthorizationHandler(ClientApplicationService clients, DeviceAuthorizationService devices) {
    super(clients);
    this.devices = devices;
  }

  @Override
  protected Future<JsonObject> respond(RoutingContext context, String client) {
    Scope scope = Scope.parse(readParameter(context, "scope"));
    return getDeviceClient(client)
        .compose(entity -> devices.create(client, checkScope(scope, entity)))
        .map(response -> new JsonObject(response.toHTTPResponse().getBody()));
  }
}
