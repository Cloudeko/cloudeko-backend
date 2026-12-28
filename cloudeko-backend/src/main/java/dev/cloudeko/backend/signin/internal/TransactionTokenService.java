package dev.cloudeko.backend.signin.internal;

import dev.cloudeko.backend.api.v1.TransactionContext;
import dev.cloudeko.backend.api.v1.TransactionToken;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.AuthenticationProvider;
import io.vertx.ext.auth.authentication.Credentials;

/**
 * Issues Transaction Tokens. Services send such a token to each other instead of the access token, so that every
 * service that works on a request has the same account and transaction id. A token is valid for 5 min.
 */
public interface TransactionTokenService extends AuthenticationProvider {

  String TYPE = "txntoken+jwt";

  /**
   * Issues a token for the account of an access token, with the details of the request from the context.
   */
  Future<TransactionToken> issue(String accessToken, TransactionContext context);

  /**
   * Issues a token for a service that acts for itself. The backend does not accept this token as an account.
   */
  Future<TransactionToken> issueForService(String service);

  /**
   * Issues a new token for the same transaction, for work that lasts longer than 5 min. The previous token can have
   * expired. It fails with {@code UNAUTHENTICATED} when the session has ended, the transaction began more than 24 h
   * ago, or the token belongs to a service.
   */
  Future<TransactionToken> renew(String token);

  /**
   * Returns the account of a token. The principal has all claims of the token. It fails with {@code UNAUTHENTICATED}
   * when the token is not valid, has expired, or belongs to a service.
   */
  @Override
  Future<User> authenticate(Credentials credentials);
}
