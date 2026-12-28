package dev.cloudeko.backend.signin.impl;

import com.google.protobuf.util.Durations;
import dev.cloudeko.backend.access.internal.KeyClient;
import dev.cloudeko.backend.signin.internal.TokenService;
import dev.cloudeko.iam.crypto.v1.Expected;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Optional;

public class TokenServiceImpl implements TokenService {

  private static final String ID_TOKEN_TYPE = "JWT";
  private static final Duration READABLE = Duration.ofHours(25);

  private final KeyClient keys;
  private final InstantSource clock;
  private final String issuer;

  public TokenServiceImpl(KeyClient keys, InstantSource clock, String issuer) {
    this.keys = keys;
    this.clock = clock;
    this.issuer = issuer;
  }

  @Override
  public Future<String> sign(String type, String audience, Instant expireTime, JsonObject claims) {
    return keys.sign(KeyClient.TOKENS, type, toTokenClaims(audience, expireTime, claims));
  }

  @Override
  public Future<String> signIdToken(String audience, Instant expireTime, JsonObject claims) {
    return keys.sign(KeyClient.ID_TOKENS, ID_TOKEN_TYPE, toTokenClaims(audience, expireTime, claims));
  }

  @Override
  public Future<Optional<JsonObject>> verify(String type, String audience, String token) {
    return verifySignature(type, audience, token)
        .map(claims -> claims.filter(value -> Instant.ofEpochSecond(value.getLong("exp")).isAfter(clock.instant())));
  }

  Future<Optional<JsonObject>> verifySignature(String type, String audience, String token) {
    return keys.verify(Expected.newBuilder()
        .setType(type)
        .setIssuer(issuer)
        .setAudience(audience)
        .setLeeway(Durations.fromSeconds(READABLE.toSeconds()))
        .build(), token);
  }

  private JsonObject toTokenClaims(String audience, Instant expireTime, JsonObject claims) {
    return claims.copy()
        .put("iss", issuer)
        .put("aud", audience)
        .put("iat", clock.instant().getEpochSecond())
        .put("exp", expireTime.getEpochSecond());
  }
}
