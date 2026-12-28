package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.auth.ClientSecretBasic;
import com.nimbusds.oauth2.sdk.pkce.CodeChallenge;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.util.MultivaluedMapUtils;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.storage.v1.AuthorizationCodeEntity;
import io.vertx.core.Future;
import io.vertx.core.http.HttpHeaders;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.UsernamePasswordCredentials;
import io.vertx.ext.web.RoutingContext;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.Map;
import java.util.Set;

class TokenHandler extends EndpointHandler {

  private final ClientApplicationService clients;
  private final AuthorizationCodeService codes;
  private final AccessTokenService accessTokens;
  private final ClientTokenService tokens;

  TokenHandler(ClientApplicationService clients, AuthorizationCodeService codes, AccessTokenService accessTokens,
      ClientTokenService tokens) {
    this.clients = clients;
    this.codes = codes;
    this.accessTokens = accessTokens;
    this.tokens = tokens;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    Map<String, List<String>> parameters = readParameters(context);
    if (!MultivaluedMapUtils.getKeysWithMoreThanOneValue(parameters, Set.of()).isEmpty()) {
      throw new OAuthException(OAuth2Error.INVALID_REQUEST.setDescription("A parameter is given twice."));
    }
    return clients.authenticate(readCredentials(context)).map(User::subject).compose(client -> {
      AuthorizationCodeGrant grant = readGrant(parameters);
      return codes.redeem(new Secret(grant.getAuthorizationCode().getValue()))
          .map(entity -> entity.filter(code -> isCodeValid(code, client, grant)).orElseThrow(() -> new OAuthException(
              OAuth2Error.INVALID_GRANT.setDescription("The code is not valid. It can be used once within 60 s, with the"
                  + " same client, redirect URI, and verifier."))));
    }).compose(code -> accessTokens.getSession(code.getSession()).recover(failure -> Future.failedFuture(
        failure instanceof StatusException
            ? new OAuthException(OAuth2Error.INVALID_GRANT.setDescription("The session has ended."))
            : failure))
        .compose(session -> tokens.issue(code, session))).compose(body -> context.response()
            .putHeader(HttpHeaders.CONTENT_TYPE, "application/json")
            .end(body.toBuffer()));
  }

  private AuthorizationCodeGrant readGrant(Map<String, List<String>> parameters) {
    try {
      return AuthorizationCodeGrant.parse(parameters);
    } catch (ParseException failure) {
      throw new OAuthException(failure);
    }
  }

  private boolean isCodeValid(AuthorizationCodeEntity code, String client, AuthorizationCodeGrant grant) {
    return code.getClient().equals(client)
        && grant.getRedirectionURI() != null
        && grant.getRedirectionURI().toString().equals(code.getRedirectUrl())
        && grant.getCodeVerifier() != null
        && CodeChallenge.compute(CodeChallengeMethod.S256, grant.getCodeVerifier()).getValue().equals(code
            .getCodeChallenge());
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
