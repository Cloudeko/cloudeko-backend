package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.auth.ClientSecretBasic;
import com.nimbusds.oauth2.sdk.util.MultivaluedMapUtils;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import io.vertx.core.Future;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.authentication.UsernamePasswordCredentials;
import io.vertx.ext.web.RoutingContext;
import java.util.Set;

abstract class ClientHandler extends EndpointHandler {

  private final ClientApplicationService clients;

  ClientHandler(ClientApplicationService clients) {
    this.clients = clients;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    if (!MultivaluedMapUtils.getKeysWithMoreThanOneValue(readParameters(context), Set.of()).isEmpty()) {
      throw new OAuthException(OAuth2Error.INVALID_REQUEST.setDescription("A parameter is given twice."));
    }
    return clients.authenticate(readCredentials(context)).compose(client -> respond(context, client.subject())).compose(
        body -> context.response().putHeader(HttpHeaders.CONTENT_TYPE, "application/json").end(body.toBuffer()));
  }

  protected abstract Future<JsonObject> respond(RoutingContext context, String client);

  protected Future<ClientApplicationEntity> getDeviceClient(String id) {
    return clients.find(id).map(client -> client.filter(ClientApplicationEntity::getDeviceSignIn).orElseThrow(
        () -> new OAuthException(OAuth2Error.UNAUTHORIZED_CLIENT.setDescription("The client application does not allow"
            + " a sign-in on a device without a browser."))));
  }

  private UsernamePasswordCredentials readCredentials(RoutingContext context) {
    UsernamePasswordCredentials form = new UsernamePasswordCredentials(readParameter(context, "client_id"),
        readParameter(context, "client_secret"));
    String authorization = context.request().getHeader(HttpHeaders.AUTHORIZATION);
    if (authorization == null) {
      return form;
    }
    ClientSecretBasic basic = readBasicCredentials(authorization);
    String client = basic.getClientID().getValue();
    if (!form.getPassword().isEmpty() || !form.getUsername().isEmpty() && !form.getUsername().equals(client)) {
      throw new OAuthException(OAuth2Error.INVALID_REQUEST.setDescription("The request names the client application"
          + " twice."));
    }
    return new UsernamePasswordCredentials(client, basic.getClientSecret().getValue());
  }

  private ClientSecretBasic readBasicCredentials(String authorization) {
    try {
      return ClientSecretBasic.parse(authorization);
    } catch (ParseException _) {
      throw new OAuthException(OAuth2Error.INVALID_CLIENT.setDescription("The header 'Authorization' must have the scheme"
          + " 'Basic' with the client ID and the secret."));
    }
  }
}
