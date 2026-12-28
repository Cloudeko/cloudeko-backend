package dev.cloudeko.backend.openid.impl;

import com.google.protobuf.ByteString;
import com.google.protobuf.util.Timestamps;
import com.nimbusds.oauth2.sdk.token.BearerTokenError;
import dev.cloudeko.backend.account.internal.Session;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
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
  private final AuthorizationCodeService codes;
  private final InstantSource clock;
  private final String audience;

  ClientTokenService(TokenService tokens, AccessTokenService accessTokens, AuthorizationCodeService codes,
      InstantSource clock, String issuer) {
    this.tokens = tokens;
    this.accessTokens = accessTokens;
    this.codes = codes;
    this.clock = clock;
    this.audience = issuer + "/oauth2/userinfo";
  }

  Future<JsonObject> issue(AuthorizationCodeEntity code, Session session) {
    Instant expireTime = Instant.ofEpochMilli(Timestamps.toMillis(code.getExpireTime()));
    JsonObject claims = new JsonObject().put("sub", session.getAccount()).put("sid", session.getId());
    JsonObject accessClaims = claims.copy().put("client_id", code.getClient()).put("jti", code.getCodeHash().toByteArray());
    if (!code.getScope().isEmpty()) {
      accessClaims.put("scope", code.getScope());
    }
    JsonObject idClaims = claims.copy().put("auth_time", session.getSignInTime().getEpochSecond());
    if (!code.getNonce().isEmpty()) {
      idClaims.put("nonce", code.getNonce());
    }
    return tokens.sign(ACCESS_TOKEN_TYPE, audience, expireTime, accessClaims).map(accessToken -> new JsonObject()
        .put("access_token", accessToken)
        .put("token_type", "Bearer")
        .put("expires_in", Duration.between(clock.instant(), expireTime).toSeconds())
        .put("scope", code.getScope())).compose(body -> List.of(code.getScope().split(" ")).contains("openid")
            ? tokens.signIdToken(code.getClient(), expireTime, idClaims).map(idToken -> body.put("id_token", idToken))
            : Future.succeededFuture(body));
  }

  Future<JsonObject> authenticate(String token) {
    return tokens.verify(ACCESS_TOKEN_TYPE, audience, token).compose(verifiedClaims -> {
      JsonObject claims = verifiedClaims.orElseThrow(() -> new OAuthException(INVALID_TOKEN));
      return codes.isAccessTokenValid(ByteString.copyFrom(claims.getBinary("jti"))).compose(isValid -> isValid
          ? accessTokens.getSession(claims.getString("sid"))
          : Future.failedFuture(new OAuthException(INVALID_TOKEN))).map(claims);
    }).recover(failure -> Future.failedFuture(failure instanceof StatusException
        ? new OAuthException(INVALID_TOKEN)
        : failure));
  }
}
