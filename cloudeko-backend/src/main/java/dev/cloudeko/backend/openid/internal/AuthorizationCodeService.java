package dev.cloudeko.backend.openid.internal;

import com.google.protobuf.ByteString;
import com.nimbusds.oauth2.sdk.AuthorizationSuccessResponse;
import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.signin.internal.SignInRequest.BrowserSignIn;
import dev.cloudeko.backend.storage.v1.AuthorizationCodeEntity;
import io.vertx.core.Future;
import java.util.Optional;

/**
 * Issues the authorization codes that client applications exchange for tokens.
 *
 * <p>
 * A code works once. When it is used a second time, somebody may have copied it, so this also revokes the access token
 * that the first use returned.
 */
public interface AuthorizationCodeService {

  /**
   * Issues a code for a signed-in account, and returns the response that brings the browser back to the client
   * application. The code is valid for 60 s.
   */
  Future<AuthorizationSuccessResponse> issue(BrowserSignIn request, Session session);

  /**
   * Redeems a code. The expiry of the returned code is the expiry of its access token, which is 1 h later. Returns an
   * empty optional when the code is wrong, has expired, or was used before.
   */
  Future<Optional<AuthorizationCodeEntity>> redeem(Secret code);

  /**
   * Checks whether the access token of a code is still valid, which means that the code was used only once.
   */
  Future<Boolean> isAccessTokenValid(ByteString codeHash);
}
