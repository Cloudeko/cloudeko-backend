package dev.cloudeko.backend.access.impl;

import com.google.protobuf.Any;
import com.google.protobuf.Message;
import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.ExchangeClient;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.iam.authentication.v1.AuthenticationGrpcClient;
import dev.cloudeko.iam.authentication.v1.ContinueExchangeRequest;
import dev.cloudeko.iam.authentication.v1.Exchange;
import dev.cloudeko.iam.authentication.v1.PasswordAnswer;
import dev.cloudeko.iam.authentication.v1.StartExchangeRequest;
import io.vertx.core.Future;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.UUID;

class ExchangeClientImpl extends IamClient implements ExchangeClient {

  private static final int MIN_PASSWORD_LENGTH = 8;
  private static final int MAX_PASSWORD_LENGTH = 128;

  private final AuthenticationGrpcClient authentication;

  ExchangeClientImpl(AuthenticationGrpcClient authentication) {
    this.authentication = authentication;
  }

  @Override
  public Future<Exchange> start(String definition) {
    return authentication.startExchange(StartExchangeRequest.newBuilder().setDefinition(definition).build());
  }

  @Override
  public Future<Exchange> startWithIdentifier(String definition, AccountName account) {
    return authentication.startExchange(StartExchangeRequest.newBuilder()
        .setDefinition(definition)
        .setIdentifier(account.id())
        .setIdentifierKind(ACCOUNT_KIND)
        .build());
  }

  @Override
  public Future<Exchange> startWithSubject(String definition, AccountName account) {
    return authentication.startExchange(StartExchangeRequest.newBuilder()
        .setDefinition(definition)
        .setSubject(account.toSubject())
        .build());
  }

  @Override
  public Future<Exchange> startRecovery(AccountName account) {
    return authentication.startExchange(StartExchangeRequest.newBuilder()
        .setDefinition(RECOVER)
        .setSubject(account.toSubject())
        .setIdentifier(account.id())
        .setIdentifierKind(ACCOUNT_KIND)
        .build());
  }

  @Override
  public Future<Exchange> continueExchange(String exchange, long revision, Message answer, Device device) {
    ContinueExchangeRequest request = ContinueExchangeRequest.newBuilder()
        .setExchange(exchange)
        .setRevision(revision)
        .setRequestId(UUID.randomUUID().toString())
        .setAnswer(Any.pack(answer))
        .putAllSessionLabels(toLabels(device))
        .build();
    return authentication.continueExchange(request).recover(failure -> Future.failedFuture(
        failure instanceof InvalidStatusException invalid ? toException(invalid) : failure));
  }

  @Override
  public void checkPasswordLength(String password) {
    int length = password.codePointCount(0, password.length());
    if (length < MIN_PASSWORD_LENGTH || length > MAX_PASSWORD_LENGTH) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "A password must have " + MIN_PASSWORD_LENGTH + " to "
          + MAX_PASSWORD_LENGTH + " characters.");
    }
  }

  @Override
  public Future<Void> setPassword(AccountName account, String password) {
    checkPasswordLength(password);
    PasswordAnswer answer = PasswordAnswer.newBuilder().setPassword(password).build();
    return startWithSubject(SET_PASSWORD, account).compose(exchange -> continueExchange(exchange.getName(), exchange
        .getRevision(), answer, Device.getDefaultInstance())).mapEmpty();
  }

  private Throwable toException(InvalidStatusException failure) {
    GrpcStatus status = failure.actualStatus();
    return switch (status) {
      case PERMISSION_DENIED -> new StatusException(status, "The credentials are wrong.");
      case INVALID_ARGUMENT -> new StatusException(status, "The credentials do not have the format that the"
          + " method requires, or the new password is the one that has expired.");
      case FAILED_PRECONDITION -> new StatusException(status, "The account cannot sign in. It is disabled,"
          + " requires a new password, or is not linked to the account at the identity provider.");
      case RESOURCE_EXHAUSTED -> new StatusException(status, "The flow had too many wrong attempts. Start a new"
          + " flow.");
      case ABORTED, NOT_FOUND -> new StatusException(GrpcStatus.ABORTED, "The step has ended. Read the flow again.");
      default -> failure;
    };
  }
}
