package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.AuthenticationServiceGrpcService;
import dev.cloudeko.backend.api.v1.CollectionServiceGrpcService;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcService;
import dev.cloudeko.backend.api.v1.TriggerServiceGrpcService;
import dev.cloudeko.backend.connection.internal.ConnectionService;
import dev.cloudeko.backend.connection.internal.ServiceConnection;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.TransactionTokenService;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.AuthenticationProvider;
import io.vertx.ext.auth.authentication.CredentialValidationException;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.common.GrpcHeaderNames;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.lang.System.Logger.Level;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

class AuthenticationHandler implements Handler<HttpServerRequest> {

  private static final System.Logger LOGGER = System.getLogger(AuthenticationHandler.class.getName());
  private static final String BEARER_SCHEME = "Bearer ";
  private static final String RECORD_SERVICE = RecordServiceGrpcService.SERVICE_NAME.fullyQualifiedName();
  private static final Set<String> OPEN_PATHS = Set.of("/" + RECORD_SERVICE + "/Connect", "/" + RECORD_SERVICE
      + "/GetStatus");
  private static final String DISCONNECT_PATH = "/" + RECORD_SERVICE + "/Disconnect";
  private static final Set<String> SERVICES_WITHOUT_ACCOUNTS = Set.of(
      AuthenticationServiceGrpcService.SERVICE_NAME.fullyQualifiedName(),
      CollectionServiceGrpcService.SERVICE_NAME.fullyQualifiedName(),
      TriggerServiceGrpcService.SERVICE_NAME.fullyQualifiedName());

  private final Map<String, AuthenticationProvider> providersByTokenType;
  private final Handler<HttpServerRequest> next;

  AuthenticationHandler(ConnectionService connections, AccessTokenService accessTokens,
      TransactionTokenService transactionTokens, Handler<HttpServerRequest> next) {
    this.providersByTokenType = Map.of("", connections, AccessTokenService.TYPE, accessTokens, TransactionTokenService.TYPE,
        transactionTokens);
    this.next = next;
  }

  @Override
  public void handle(HttpServerRequest request) {
    if (OPEN_PATHS.contains(request.path())) {
      next.handle(request);
      return;
    }
    Context context = Vertx.currentContext();
    request.pause();
    Future.succeededFuture().compose(_ -> authenticate(request)).onSuccess(user -> {
      UserLocal.USER.put(context, user);
      next.handle(request);
      request.resume();
    }).onFailure(failure -> fail(request, failure));
  }

  private Future<User> authenticate(HttpServerRequest request) {
    String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
    if (authorization == null || !authorization.startsWith(BEARER_SCHEME)) {
      throw new CredentialValidationException("The call has no 'authorization: Bearer' token. Connect first.");
    }
    String token = authorization.substring(BEARER_SCHEME.length());
    AuthenticationProvider provider = providersByTokenType.get(readType(token));
    if (provider == null) {
      throw new CredentialValidationException("The token is not valid.");
    }
    return provider.authenticate(new TokenCredentials(token)).map(user -> {
      String service = request.path().substring(1, Math.max(request.path().lastIndexOf('/'), 1));
      boolean needsService = SERVICES_WITHOUT_ACCOUNTS.contains(service) || request.path().equals(DISCONNECT_PATH);
      if (needsService && !(user instanceof ServiceConnection)) {
        throw new StatusException(GrpcStatus.PERMISSION_DENIED, "Only a service can make this call, not an account.");
      }
      return user;
    });
  }

  private String readType(String token) {
    if (!token.contains(".")) {
      return "";
    }
    try {
      Buffer header = Buffer.buffer(Base64.getUrlDecoder().decode(token.substring(0, token.indexOf('.'))));
      return header.toJsonValue() instanceof JsonObject fields ? fields.getString("typ", "") : "";
    } catch (IllegalArgumentException | DecodeException _) {
      throw new CredentialValidationException("The token is not valid.");
    }
  }

  private void fail(HttpServerRequest request, Throwable failure) {
    StatusException status = switch (failure) {
      case StatusException exception -> exception;
      case CredentialValidationException exception -> new StatusException(GrpcStatus.UNAUTHENTICATED, exception
          .getMessage());
      default -> {
        LOGGER.log(Level.ERROR, "A call could not be authenticated.", failure);
        yield new StatusException(GrpcStatus.INTERNAL, "The call failed because of an internal error. The log"
            + " of the backend has the details.");
      }
    };
    request.resume();
    request.response()
        .putHeader(HttpHeaders.CONTENT_TYPE, "application/grpc")
        .putHeader(GrpcHeaderNames.GRPC_STATUS, Integer.toString(status.status().code))
        .putHeader(GrpcHeaderNames.GRPC_MESSAGE, URLEncoder.encode(status.message(), StandardCharsets.UTF_8).replace("+",
            "%20"))
        .end();
  }
}
