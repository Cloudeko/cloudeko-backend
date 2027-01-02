package dev.cloudeko.backend.openid.impl;

import com.google.protobuf.ByteString;
import com.google.protobuf.util.Timestamps;
import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.device.DeviceCodeGrant;
import com.nimbusds.oauth2.sdk.pkce.CodeChallenge;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.token.BearerTokenError;
import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.openid.internal.DeviceAuthorizationService;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.TokenService;
import dev.cloudeko.backend.storage.v1.AuthorizationCodeEntity;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.grpc.server.StatusException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;

class ClientTokenService {

  private static final String ACCESS_TOKEN_TYPE = "at+jwt";
  private static final BearerTokenError INVALID_TOKEN = BearerTokenError.INVALID_TOKEN.setDescription(
      "The access token is not valid.");

  private final TokenService tokens;
  private final AccessTokenService accessTokens;
  private final SessionClient sessions;
  private final AuthorizationCodeService codes;
  private final DeviceAuthorizationService devices;
  private final InstantSource clock;
  private final String audience;

  ClientTokenService(TokenService tokens, AccessTokenService accessTokens, SessionClient sessions,
      AuthorizationCodeService codes, DeviceAuthorizationService devices, InstantSource clock, String issuer) {
    this.tokens = tokens;
    this.accessTokens = accessTokens;
    this.sessions = sessions;
    this.codes = codes;
    this.devices = devices;
    this.clock = clock;
    this.audience = issuer + "/oauth2/userinfo";
  }

  /**
   * Exchanges a code that the browser brought back to the client application. Its access token only gives access to the
   * profile of the person.
   */
  Future<JsonObject> redeem(String client, AuthorizationCodeGrant grant) {
    return codes.redeem(new Secret(grant.getAuthorizationCode().getValue())).compose(match -> {
      AuthorizationCodeEntity code = match.filter(entity -> isCodeValid(entity, client, grant)).orElseThrow(
          () -> new OAuthException(OAuth2Error.INVALID_GRANT.setDescription("The code is not valid. It can be used once"
              + " within 60 s, with the same client, redirect URI, and verifier.")));
      return failGrant("The session has ended.", accessTokens.getSession(code.getSession())).compose(
          session -> issue(code, session));
    });
  }

  /**
   * Exchanges the code of a device for the tokens of the session that the person created. The access token gives the
   * same access as the one that the application of this installation gets.
   */
  Future<JsonObject> redeem(String client, DeviceCodeGrant grant, Device device) {
    return devices.redeem(client, grant.getDeviceCode()).compose(refreshToken -> refresh(client, refreshToken, device));
  }

  Future<JsonObject> refresh(String client, RefreshTokenGrant grant, Device device) {
    return refresh(client, new Secret(grant.getRefreshToken().getValue()), device);
  }

  /**
   * Checks an access token that a client application got, and returns the id of the account as {@code sub} and the
   * {@code scope}.
   */
  Future<JsonObject> authenticate(String token) {
    return tokens.verify(ACCESS_TOKEN_TYPE, audience, token)
        .compose(claims -> claims.isPresent() ? checkCode(claims.get()) : authenticateDevice(token))
        .recover(failure -> Future.failedFuture(failure instanceof StatusException
            ? new OAuthException(INVALID_TOKEN)
            : failure));
  }

  private Future<JsonObject> checkCode(JsonObject claims) {
    return codes.isAccessTokenValid(ByteString.copyFrom(claims.getBinary("jti"))).compose(isValid -> isValid
        ? accessTokens.getSession(claims.getString("sid"))
        : Future.failedFuture(new OAuthException(INVALID_TOKEN))).map(claims);
  }

  private Future<JsonObject> authenticateDevice(String token) {
    return accessTokens.getSessionByToken(token).map(session -> {
      if (session.getClient().isEmpty()) {
        throw new OAuthException(INVALID_TOKEN);
      }
      return new JsonObject().put("sub", session.account()).put("scope", session.getScope());
    });
  }

  private Future<JsonObject> refresh(String client, Secret refreshToken, Device device) {
    return failGrant("The refresh token is not valid, or its session has ended.", accessTokens.refresh(refreshToken.value(),
        device)).compose(sessionTokens -> issue(client, sessionTokens));
  }

  private Future<JsonObject> issue(AuthorizationCodeEntity code, Session session) {
    Instant expireTime = Instant.ofEpochMilli(Timestamps.toMillis(code.getExpireTime()));
    JsonObject claims = new JsonObject()
        .put("sub", session.account())
        .put("sid", session.id())
        .put("client_id", code.getClient())
        .put("jti", code.getCodeHash().toByteArray());
    if (!code.getScope().isEmpty()) {
      claims.put("scope", code.getScope());
    }
    JsonObject idClaims = toIdClaims(session);
    if (!code.getNonce().isEmpty()) {
      idClaims.put("nonce", code.getNonce());
    }
    return tokens.sign(ACCESS_TOKEN_TYPE, audience, expireTime, claims).compose(accessToken -> addIdToken(new JsonObject()
        .put("access_token", accessToken)
        .put("token_type", "Bearer")
        .put("expires_in", Duration.between(clock.instant(), expireTime).toSeconds())
        .put("scope", code.getScope()), code.getClient(), expireTime, idClaims));
  }

  private Future<JsonObject> issue(String client, Tokens sessionTokens) {
    return failGrant("The session has ended.", accessTokens.getSession(sessionTokens.getSession())).compose(session -> {
      if (!session.getClient().equals(client)) {
        return sessions.end(session.id()).compose(_ -> Future.failedFuture(new OAuthException(OAuth2Error.INVALID_GRANT
            .setDescription("The refresh token belongs to another client application."))));
      }
      Instant expireTime = Instant.ofEpochMilli(Timestamps.toMillis(sessionTokens.getExpireTime()));
      return addIdToken(new JsonObject()
          .put("access_token", sessionTokens.getAccessToken())
          .put("token_type", "Bearer")
          .put("expires_in", Duration.between(clock.instant(), expireTime).toSeconds())
          .put("refresh_token", sessionTokens.getRefreshToken())
          .put("scope", session.getScope()), client, expireTime, toIdClaims(session));
    });
  }

  private JsonObject toIdClaims(Session session) {
    return new JsonObject().put("sub", session.account()).put("sid", session.id()).put("auth_time", session.signInTime()
        .getEpochSecond());
  }

  private Future<JsonObject> addIdToken(JsonObject body, String client, Instant expireTime, JsonObject claims) {
    return List.of(body.getString("scope").split(" ")).contains("openid")
        ? tokens.signIdToken(client, expireTime, claims).map(idToken -> body.put("id_token", idToken))
        : Future.succeededFuture(body);
  }

  private boolean isCodeValid(AuthorizationCodeEntity code, String client, AuthorizationCodeGrant grant) {
    return code.getClient().equals(client)
        && grant.getRedirectionURI() != null
        && grant.getRedirectionURI().toString().equals(code.getRedirectUrl())
        && grant.getCodeVerifier() != null
        && CodeChallenge.compute(CodeChallengeMethod.S256, grant.getCodeVerifier()).getValue().equals(code
            .getCodeChallenge());
  }

  private <T> Future<T> failGrant(String message, Future<T> call) {
    return call.recover(failure -> Future.failedFuture(failure instanceof StatusException
        ? new OAuthException(OAuth2Error.INVALID_GRANT.setDescription(message))
        : failure));
  }
}
