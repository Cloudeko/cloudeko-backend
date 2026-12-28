package dev.cloudeko.backend.access.internal;

import dev.cloudeko.iam.crypto.v1.Expected;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Optional;

public interface KeyClient {

  String SESSIONS = "keys/sessions";
  String FACTORS = "keys/factors";
  String ACCESS_TOKENS = "keys/access-tokens";
  String TOKENS = "keys/tokens";
  String ID_TOKENS = "keys/id-tokens";

  /**
   * Signs a JSON Web Token (JWT) with these claims and returns it.
   *
   * @param key the name of the key, which is {@link #TOKENS} or {@link #ID_TOKENS}
   * @param type the {@code typ} header of the token, such as {@code JWT}
   */
  Future<String> sign(String key, String type, JsonObject claims);

  /**
   * Verifies a token of the key {@link #TOKENS} and returns its claims. Returns an empty optional when the signature is
   * wrong, or when the token does not have the expected type, issuer, or audience.
   */
  Future<Optional<JsonObject>> verify(Expected expected, String token);

  /**
   * Lists the public keys that verify the tokens of both keys, as JSON Web Keys.
   */
  Future<List<JsonObject>> listPublicKeys();
}
