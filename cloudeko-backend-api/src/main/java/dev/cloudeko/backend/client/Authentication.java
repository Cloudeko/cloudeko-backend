package dev.cloudeko.backend.client;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Struct;
import com.google.protobuf.util.JsonFormat;
import dev.cloudeko.backend.api.v1.AuthenticationServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.IssueServiceTokenRequest;
import dev.cloudeko.backend.api.v1.IssueTransactionTokenRequest;
import dev.cloudeko.backend.api.v1.RefreshSessionRequest;
import dev.cloudeko.backend.api.v1.RenewTransactionTokenRequest;
import dev.cloudeko.backend.api.v1.SignOutRequest;
import dev.cloudeko.backend.api.v1.Subject;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.api.v1.TransactionContext;
import dev.cloudeko.backend.api.v1.TransactionToken;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.AuthenticationProvider;
import io.vertx.ext.auth.authentication.Credentials;
import io.vertx.ext.auth.authentication.TokenCredentials;

/**
 * Signs people in, verifies their tokens, and ends their sessions. {@link BackendConnection#authentication()} returns
 * it.
 *
 * <h2>Sign-in</h2>
 *
 * <p>
 * The backend stores the passwords and other factors of the accounts, but it has no login page. The application shows
 * its own page and uses a {@link Flow} to find out what to ask for. When the sign-in is complete, the backend creates a
 * session and returns two tokens:
 *
 * <ul>
 * <li>The access token identifies the account. The browser sends it with each request. It expires after 5 min.
 * <li>The refresh token is exchanged for new tokens with {@link #refresh(String)}, before or after the access token
 * expires.
 * </ul>
 *
 * <p>
 * A session ends 30 days after the sign-in, after 7 days without a refresh, or when {@link #signOut(String)} is called.
 *
 * <h2>Verification</h2>
 *
 * <p>
 * An {@code Authentication} is a Vert.x {@link AuthenticationProvider}, so it works with every Vert.x handler that
 * needs one:
 *
 * <pre>{@code
 * connection.authentication().authenticate(new TokenCredentials(accessToken))
 *     .onSuccess(user -> System.out.println("Signed in as " + user.subject()));
 * }</pre>
 *
 * <h2><a id="transaction-tokens">Transaction Tokens</a></h2>
 *
 * <p>
 * One request often leads to calls and events between several services. They should not pass the access token on.
 * Instead, the service that receives the request exchanges it for a Transaction Token with
 * {@link #issueTransactionToken}. This token identifies the account and the request. It is accepted by
 * {@link #authenticate} and {@link BackendConnection#asSubject}.
 */
public class Authentication implements AuthenticationProvider {

  private final BackendConnection connection;
  private final Backend backend;

  Authentication(BackendConnection connection) {
    this.connection = connection;
    this.backend = connection.asService();
  }

  /**
   * Verifies an access token or a Transaction Token, and returns the account that it belongs to.
   *
   * <p>
   * The {@linkplain User#subject() subject} of the returned user is the id of the account. Its principal has these
   * claims:
   *
   * <ul>
   * <li>{@code sid}: the id of the session
   * <li>{@code auth_time}: when the person signed in, in seconds since the epoch
   * <li>{@code txn}: the id of the transaction, for a Transaction Token
   * <li>{@code tctx}: the claims that the application added to the Transaction Token
   * </ul>
   *
   * @param credentials the token, as {@link TokenCredentials}
   * @return a future that completes with the user, or fails with {@code UNAUTHENTICATED} when the token is not valid,
   * has expired, or belongs to a session that has ended
   * @throws IllegalArgumentException when the credentials are not {@link TokenCredentials}
   */
  @Override
  public Future<User> authenticate(Credentials credentials) {
    if (!(credentials instanceof TokenCredentials token)) {
      throw new IllegalArgumentException("Credentials of the type '" + credentials.getClass().getSimpleName()
          + "' are no token.");
    }
    return connection.asSubject(token.getToken()).getSubject().map(this::toUser);
  }

  /**
   * Returns the flows, to start a new one. This method makes no call.
   *
   * @return the flows
   */
  public FlowCollection flows() {
    return new FlowCollection(backend);
  }

  /**
   * Returns a reference to a flow that was started before. This method makes no call.
   *
   * @param id the id of the flow
   * @return the reference
   * @see Flow#getId()
   */
  public FlowReference flow(String id) {
    return new FlowReference(backend, id);
  }

  /**
   * Exchanges a refresh token for a new access token and a new refresh token.
   *
   * <p>
   * Each refresh token works once. When a token is used a second time, someone may have copied it, so the backend ends
   * the session.
   *
   * @param refreshToken the refresh token
   * @return a future that completes with the new tokens, or fails with {@code UNAUTHENTICATED} when the token is not
   * valid or the session has ended
   */
  public Future<Tokens> refresh(String refreshToken) {
    return refresh(refreshToken, Device.getDefaultInstance());
  }

  /**
   * Exchanges a refresh token for new tokens like {@link #refresh(String)}, and replaces the device of the session. An
   * application calls this method so that the list of sessions shows the address that the person used last.
   *
   * @param refreshToken the refresh token
   * @param device the IP address and the user agent of the browser. An empty message keeps the device of the session
   * @return a future that completes with the new tokens, or fails with {@code UNAUTHENTICATED} when the token is not
   * valid or the session has ended
   * @see Flow#withDevice(Device)
   */
  public Future<Tokens> refresh(String refreshToken, Device device) {
    return backend.send(AuthenticationServiceGrpcClient.RefreshSession, RefreshSessionRequest.newBuilder()
        .setRefreshToken(refreshToken).setDevice(device).build());
  }

  /**
   * Ends the session of an access token. Its access token and refresh token stop working.
   *
   * @param accessToken the access token
   * @return a future that completes when the session has ended
   */
  public Future<Void> signOut(String accessToken) {
    return backend.send(AuthenticationServiceGrpcClient.SignOut, SignOutRequest.newBuilder().setAccessToken(accessToken)
        .build()).mapEmpty();
  }

  /**
   * Exchanges an access token for a {@linkplain ##transaction-tokens Transaction Token}, which expires after 5 min.
   *
   * @param accessToken the access token of the person who made the request
   * @param context the details of the request that the token contains, such as its path and the IP address of the
   * browser
   * @return a future that completes with the Transaction Token
   */
  public Future<TransactionToken> issueTransactionToken(String accessToken, TransactionContext context) {
    return backend.send(AuthenticationServiceGrpcClient.IssueTransactionToken, IssueTransactionTokenRequest.newBuilder()
        .setAccessToken(accessToken).setContext(context).build());
  }

  /**
   * Exchanges a Transaction Token for a new one with the same account and transaction. The old token can have expired
   * already. A service uses this when it processes an event long after the request that caused it.
   *
   * @param token the Transaction Token
   * @return a future that completes with the new token, or fails with {@code UNAUTHENTICATED} when the session has
   * ended or the transaction began more than 24 h ago
   */
  public Future<TransactionToken> renewTransactionToken(String token) {
    return backend.send(AuthenticationServiceGrpcClient.RenewTransactionToken, RenewTransactionTokenRequest.newBuilder()
        .setToken(token).build());
  }

  /**
   * Issues a token that identifies this service in place of an account. A service adds it to a call or an event that no
   * request caused, so that the receiver can verify who sent it. The token gives no access to records.
   *
   * @return a future that completes with the token, which expires after 5 min
   */
  public Future<TransactionToken> issueServiceToken() {
    return backend.send(AuthenticationServiceGrpcClient.IssueServiceToken, IssueServiceTokenRequest.getDefaultInstance());
  }

  private User toUser(Subject subject) {
    JsonObject principal = new JsonObject()
        .put("sub", subject.getAccount())
        .put("sid", subject.getSession())
        .put("auth_time", subject.getAuthenticationTime().getSeconds());
    if (!subject.getTransaction().isEmpty()) {
      principal.put("txn", subject.getTransaction()).put("tctx", toJson(subject.getClaims()));
    }
    return User.create(principal);
  }

  private JsonObject toJson(Struct claims) {
    try {
      return new JsonObject(JsonFormat.printer().print(claims));
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("The backend returned claims that are not valid JSON.", failure);
    }
  }
}
