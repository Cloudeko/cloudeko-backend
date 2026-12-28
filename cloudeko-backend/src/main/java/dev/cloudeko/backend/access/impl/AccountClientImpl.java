package dev.cloudeko.backend.access.impl;

import dev.cloudeko.backend.access.internal.AccountClient;
import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.iam.authentication.v1.Account;
import dev.cloudeko.iam.authentication.v1.AddIdentifierRequest;
import dev.cloudeko.iam.authentication.v1.AuthenticateRequest;
import dev.cloudeko.iam.authentication.v1.AuthenticationGrpcClient;
import dev.cloudeko.iam.authentication.v1.CreateAccountRequest;
import dev.cloudeko.iam.authentication.v1.DeleteAccountRequest;
import dev.cloudeko.iam.authentication.v1.DeleteFactorRequest;
import dev.cloudeko.iam.authentication.v1.EndSessionRequest;
import dev.cloudeko.iam.authentication.v1.ExpirePasswordRequest;
import dev.cloudeko.iam.authentication.v1.Factor;
import dev.cloudeko.iam.authentication.v1.ListFactorsRequest;
import dev.cloudeko.iam.authentication.v1.ListFactorsResponse;
import dev.cloudeko.iam.authentication.v1.RefreshSessionRequest;
import dev.cloudeko.iam.authentication.v1.TokenSet;
import io.vertx.core.Future;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

class AccountClientImpl extends IamClient implements AccountClient {

  private static final String FACTOR_PREFIX = "factors/";
  private static final String SESSION_PREFIX = "sessions/";

  private final AuthenticationGrpcClient authentication;

  AccountClientImpl(AuthenticationGrpcClient authentication) {
    this.authentication = authentication;
  }

  @Override
  public Future<Void> create(AccountName account) {
    CreateAccountRequest request = CreateAccountRequest.newBuilder()
        .setSubject(SYSTEM)
        .setAccountId(account.id())
        .setKind(Account.Kind.HUMAN)
        .build();
    AddIdentifierRequest identifier = AddIdentifierRequest.newBuilder()
        .setSubject(SYSTEM)
        .setAccount(account.toString())
        .setKind(ExchangeClient.ACCOUNT_KIND)
        .setValue(account.id())
        .setPrimary(true)
        .build();
    return ignoreStatus(GrpcStatus.ALREADY_EXISTS, authentication.createAccount(request)).compose(_ -> ignoreStatus(
        GrpcStatus.ALREADY_EXISTS, authentication.addIdentifier(identifier)));
  }

  @Override
  public Future<Void> delete(AccountName account) {
    DeleteAccountRequest request = DeleteAccountRequest.newBuilder()
        .setSubject(SYSTEM)
        .setName(account.toString())
        .build();
    return ignoreStatus(GrpcStatus.NOT_FOUND,
        ignoreStatus(GrpcStatus.PERMISSION_DENIED, authentication.deleteAccount(request)));
  }

  @Override
  public Future<List<Factor>> listFactors(AccountName account) {
    ListFactorsRequest request = ListFactorsRequest.newBuilder()
        .setSubject(SYSTEM)
        .setAccount(account.toString())
        .build();
    return authentication.listFactors(request).map(ListFactorsResponse::getFactorsList).recover(
        failure -> hasStatus(failure, GrpcStatus.NOT_FOUND) || hasStatus(failure, GrpcStatus.PERMISSION_DENIED)
            ? Future.succeededFuture(List.of())
            : Future.failedFuture(failure));
  }

  @Override
  public String getFactorId(Factor factor) {
    return factor.getName().substring(FACTOR_PREFIX.length());
  }

  @Override
  public Future<Void> deleteFactor(String factor) {
    DeleteFactorRequest request = DeleteFactorRequest.newBuilder()
        .setSubject(SYSTEM)
        .setName(FACTOR_PREFIX + factor)
        .build();
    return authentication.deleteFactor(request).<Void> mapEmpty().recover(failure -> Future.failedFuture(hasStatus(
        failure, GrpcStatus.FAILED_PRECONDITION)
            ? new StatusException(GrpcStatus.FAILED_PRECONDITION, "Factor '" + factor
                + "' is the last one that its account can sign in with.")
            : failure));
  }

  @Override
  public Future<Void> expirePassword(AccountName account) {
    ExpirePasswordRequest request = ExpirePasswordRequest.newBuilder()
        .setSubject(SYSTEM)
        .setAccount(account.toString())
        .build();
    return authentication.expirePassword(request).<Void> mapEmpty().recover(failure -> Future.failedFuture(hasStatus(
        failure, GrpcStatus.FAILED_PRECONDITION)
            ? new StatusException(GrpcStatus.FAILED_PRECONDITION, "Account '" + account.id() + "' has no password.")
            : failure));
  }

  @Override
  public Future<String> authenticate(String accessToken) {
    AuthenticateRequest request = AuthenticateRequest.newBuilder().setAccessToken(accessToken).build();
    return authentication.authenticate(request).map(principal -> getSessionId(principal.getSession())).recover(
        failure -> failAuthentication(failure, "The access token is not valid."));
  }

  @Override
  public Future<TokenSet> refresh(String refreshToken) {
    RefreshSessionRequest request = RefreshSessionRequest.newBuilder().setRefreshToken(refreshToken).build();
    return authentication.refreshSession(request)
        .recover(failure -> failAuthentication(failure, "The refresh token is not valid, or"
            + " its session has ended."));
  }

  @Override
  public Future<Void> endSession(String session) {
    EndSessionRequest request = EndSessionRequest.newBuilder()
        .setSubject(SYSTEM)
        .setName(SESSION_PREFIX + session)
        .build();
    return ignoreStatus(GrpcStatus.NOT_FOUND, ignoreStatus(GrpcStatus.PERMISSION_DENIED, authentication.endSession(request)));
  }

  @Override
  public String getSessionId(String name) {
    return name.substring(SESSION_PREFIX.length());
  }

  private <T> Future<T> failAuthentication(Throwable failure, String message) {
    boolean isAuthenticationFailure = failure instanceof InvalidStatusException && !hasStatus(failure, GrpcStatus.INTERNAL)
        && !hasStatus(failure, GrpcStatus.UNAVAILABLE);
    return Future.failedFuture(isAuthenticationFailure ? new StatusException(GrpcStatus.UNAUTHENTICATED, message) : failure);
  }
}
