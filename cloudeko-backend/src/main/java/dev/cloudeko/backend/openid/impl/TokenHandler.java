package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.device.DeviceCodeGrant;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import io.vertx.core.Future;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import java.util.List;
import java.util.Map;
import java.util.Objects;

class TokenHandler extends ClientHandler {

  private final ClientTokenService tokens;

  TokenHandler(ClientApplicationService clients, ClientTokenService tokens) {
    super(clients);
    this.tokens = tokens;
  }

  @Override
  protected Future<JsonObject> respond(RoutingContext context, String client) {
    Map<String, List<String>> parameters = readParameters(context);
    try {
      return switch (readParameter(context, "grant_type")) {
        case "urn:ietf:params:oauth:grant-type:device_code" -> {
          DeviceCodeGrant grant = DeviceCodeGrant.parse(parameters);
          yield getDeviceClient(client).compose(_ -> tokens.redeem(client, grant, readDevice(context)));
        }
        case "refresh_token" -> {
          RefreshTokenGrant grant = RefreshTokenGrant.parse(parameters);
          yield getDeviceClient(client).compose(_ -> tokens.refresh(client, grant, readDevice(context)));
        }
        default -> tokens.redeem(client, AuthorizationCodeGrant.parse(parameters));
      };
    } catch (ParseException failure) {
      throw new OAuthException(failure);
    }
  }

  private Device readDevice(RoutingContext context) {
    return Device.newBuilder().setUserAgent(Objects.requireNonNullElse(context.request().getHeader(HttpHeaders.USER_AGENT),
        "")).build();
  }
}
