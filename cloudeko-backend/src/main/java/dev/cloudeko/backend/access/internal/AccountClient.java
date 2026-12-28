package dev.cloudeko.backend.access.internal;

import dev.cloudeko.iam.authentication.v1.Factor;
import dev.cloudeko.iam.authentication.v1.TokenSet;
import io.vertx.core.Future;
import java.util.List;

public interface AccountClient {

  /**
   * Creates an account without credentials in Cloudeko IAM. This has no effect when the account exists.
   */
  Future<Void> create(AccountName account);

  /**
   * Deletes an account and its credentials from Cloudeko IAM. This has no effect when the account does not exist.
   */
  Future<Void> delete(AccountName account);

  /**
   * Lists the factors with which an account can sign in. The list is empty when the account does not exist.
   */
  Future<List<Factor>> listFactors(AccountName account);

  /**
   * Returns the id of a factor, which is its name in Cloudeko IAM without the prefix.
   */
  String getFactorId(Factor factor);

  /**
   * Deletes a factor by its id. It fails with {@code FAILED_PRECONDITION} when the account cannot sign in without it.
   */
  Future<Void> deleteFactor(String factor);

  /**
   * Makes the password of an account expire now. The next sign-in with it requires a new password. It fails with
   * {@code FAILED_PRECONDITION} when the account has no password.
   */
  Future<Void> expirePassword(AccountName account);

  /**
   * Checks an access token and returns the id of its session. It fails with {@code UNAUTHENTICATED} when the token is
   * not valid.
   */
  Future<String> authenticate(String accessToken);

  /**
   * Exchanges a refresh token for new tokens of the same session. It fails with {@code UNAUTHENTICATED} when the
   * token is not valid or the session has ended.
   */
  Future<TokenSet> refresh(String refreshToken);

  /**
   * Ends a session by its id. This has no effect when the session has already ended.
   */
  Future<Void> endSession(String session);

  /**
   * Returns the id of a session, which is its name in Cloudeko IAM without the prefix.
   */
  String getSessionId(String name);
}
