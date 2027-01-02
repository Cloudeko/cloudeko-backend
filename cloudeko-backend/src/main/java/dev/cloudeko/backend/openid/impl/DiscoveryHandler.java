package dev.cloudeko.backend.openid.impl;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.oauth2.sdk.GrantType;
import com.nimbusds.oauth2.sdk.ResponseMode;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.Scope;
import com.nimbusds.oauth2.sdk.auth.ClientAuthenticationMethod;
import com.nimbusds.oauth2.sdk.id.Issuer;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.openid.connect.sdk.SubjectType;
import com.nimbusds.openid.connect.sdk.op.OIDCProviderMetadata;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import io.vertx.core.Future;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import java.net.URI;
import java.util.List;

class DiscoveryHandler extends EndpointHandler {

  private final JsonObject document;

  DiscoveryHandler(String issuer) {
    OIDCProviderMetadata metadata = new OIDCProviderMetadata(new Issuer(issuer), List.of(SubjectType.PUBLIC), URI.create(
        issuer + "/oauth2/jwks"));
    metadata.setAuthorizationEndpointURI(URI.create(issuer + "/oauth2/authorize"));
    metadata.setTokenEndpointURI(URI.create(issuer + "/oauth2/token"));
    metadata.setUserInfoEndpointURI(URI.create(issuer + "/oauth2/userinfo"));
    metadata.setScopes(Scope.parse(ClientApplicationService.SCOPES));
    metadata.setResponseTypes(List.of(ResponseType.CODE));
    metadata.setResponseModes(List.of(ResponseMode.QUERY));
    metadata.setDeviceAuthorizationEndpointURI(URI.create(issuer + "/oauth2/device_authorization"));
    metadata.setGrantTypes(List.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN, GrantType.DEVICE_CODE));
    metadata.setIDTokenJWSAlgs(List.of(JWSAlgorithm.RS256));
    metadata.setTokenEndpointAuthMethods(List.of(ClientAuthenticationMethod.CLIENT_SECRET_BASIC,
        ClientAuthenticationMethod.CLIENT_SECRET_POST, ClientAuthenticationMethod.NONE));
    metadata.setCodeChallengeMethods(List.of(CodeChallengeMethod.S256));
    metadata.setClaims(List.of("sub", "sid", "auth_time", "nonce", "name", "preferred_username", "email"));
    metadata.setSupportsAuthorizationResponseIssuerParam(true);
    metadata.setSupportsRequestURIParam(false);
    this.document = new JsonObject(metadata.toJSONObject());
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    return context.response().putHeader(HttpHeaders.CACHE_CONTROL, "public, max-age=300").putHeader(
        HttpHeaders.CONTENT_TYPE, "application/json").end(document.toBuffer());
  }
}
