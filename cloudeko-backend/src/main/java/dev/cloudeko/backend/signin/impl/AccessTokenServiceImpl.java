package dev.cloudeko.backend.signin.impl;

import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.CredentialValidationException;
import io.vertx.ext.auth.authentication.Credentials;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

public class AccessTokenServiceImpl implements AccessTokenService {

  private final SessionClient sessions;
  private final AccountService accounts;

  public AccessTokenServiceImpl(SessionClient sessions, AccountService accounts) {
    this.sessions = sessions;
    this.accounts = accounts;
  }

  @Override
  public Future<User> authenticate(Credentials credentials) {
    return credentials instanceof TokenCredentials token
        ? getSessionByToken(token.getToken()).map(session -> User.create(new JsonObject()
            .put("sub", session.account())
            .put("sid", session.id())
            .put("auth_time", session.signInTime().getEpochSecond())))
        : Future.failedFuture(new CredentialValidationException("The credentials are not a token."));
  }

  @Override
  public Future<Session> getSessionByToken(String accessToken) {
    return sessions.authenticate(accessToken).compose(this::checkAccount);
  }

  @Override
  public Future<Session> getSession(String id) {
    return sessions.find(id)
        .map(session -> session.orElseThrow(() -> new StatusException(GrpcStatus.UNAUTHENTICATED,
            "The session has ended.")))
        .compose(this::checkAccount);
  }

  @Override
  public Future<Tokens> refresh(String refreshToken, Device device) {
    return sessions.refresh(refreshToken, device).compose(tokens -> getSession(tokens.getSession()).map(tokens));
  }

  @Override
  public Future<Void> signOut(String accessToken) {
    return getSessionByToken(accessToken).compose(session -> sessions.end(session.id()));
  }

  private Future<Session> checkAccount(Session session) {
    return accounts.find(session.account()).map(account -> {
      if (account.isEmpty() || account.get().isDisabled()) {
        throw new StatusException(GrpcStatus.UNAUTHENTICATED, "The account '" + session.account() + "' is disabled.");
      }
      return session;
    });
  }
}
