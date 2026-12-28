package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.AccountClient;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.account.internal.Session;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.iam.authentication.v1.TokenSet;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.CredentialValidationException;
import io.vertx.ext.auth.authentication.Credentials;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

public class AccessTokenServiceImpl implements AccessTokenService {

  private final AccountClient client;
  private final SessionService sessions;
  private final AccountService accounts;

  public AccessTokenServiceImpl(AccountClient client, AccountService accounts, SessionService sessions) {
    this.client = client;
    this.accounts = accounts;
    this.sessions = sessions;
  }

  @Override
  public Future<User> authenticate(Credentials credentials) {
    return credentials instanceof TokenCredentials token
        ? getSessionByToken(token.getToken()).map(session -> User.create(new JsonObject()
            .put("sub", session.getAccount())
            .put("sid", session.getId())
            .put("auth_time", session.getSignInTime().getEpochSecond())))
        : Future.failedFuture(new CredentialValidationException("The credentials are not a token."));
  }

  @Override
  public Future<Session> getSessionByToken(String accessToken) {
    return client.authenticate(accessToken).compose(this::getSession);
  }

  @Override
  public Future<Session> getSession(String id) {
    return sessions.find(id).compose(existingSession -> {
      Session session = existingSession.orElseThrow(() -> new StatusException(GrpcStatus.UNAUTHENTICATED,
          "The session has ended."));
      return accounts.find(session.getAccount()).map(account -> {
        if (account.isEmpty() || account.get().isDisabled()) {
          throw new StatusException(GrpcStatus.UNAUTHENTICATED, "The account '" + session.getAccount() + "' is disabled.");
        }
        return session;
      });
    });
  }

  @Override
  public Future<Tokens> refresh(String refreshToken) {
    return client.refresh(refreshToken).compose(tokens -> getSession(client.getSessionId(tokens.getSession())).compose(
        sessions::extend).map(toTokens(tokens)));
  }

  @Override
  public Future<Void> signOut(String accessToken) {
    return getSessionByToken(accessToken).compose(session -> sessions.end(session.getId()));
  }

  Tokens toTokens(TokenSet tokens) {
    return Tokens.newBuilder().setAccessToken(tokens.getAccessToken()).setExpireTime(tokens.getAccessTokenExpireTime())
        .setRefreshToken(tokens.getRefreshToken()).setSession(client.getSessionId(tokens.getSession())).build();
  }
}
