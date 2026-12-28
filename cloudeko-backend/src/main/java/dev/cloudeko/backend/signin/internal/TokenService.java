package dev.cloudeko.backend.signin.internal;

import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.time.Instant;
import java.util.Optional;

public interface TokenService {

  /**
   * Signs a token with these claims and returns it. This adds the issuer, the audience, the current time, and the
   * expiry. The algorithm is ES256.
   *
   * @param type the {@code typ} header of the token, such as {@code JWT}
   */
  Future<String> sign(String type, String audience, Instant expireTime, JsonObject claims);

  /**
   * Signs an ID token in the same way as {@link #sign}, but with RS256. Every client application of OpenID Connect
   * supports this algorithm.
   */
  Future<String> signIdToken(String audience, Instant expireTime, JsonObject claims);

  /**
   * Verifies a token of {@link #sign} and returns its claims. Returns an empty optional when the signature is wrong,
   * when the token has another type or audience, or when it has expired.
   */
  Future<Optional<JsonObject>> verify(String type, String audience, String token);
}
