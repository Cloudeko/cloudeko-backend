package dev.cloudeko.backend.signin.impl;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Struct;
import com.google.protobuf.Timestamp;
import com.google.protobuf.util.JsonFormat;
import dev.cloudeko.backend.api.v1.TransactionContext;
import dev.cloudeko.backend.api.v1.TransactionToken;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.TransactionTokenService;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.User;
import io.vertx.ext.auth.authentication.CredentialValidationException;
import io.vertx.ext.auth.authentication.Credentials;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Optional;
import java.util.UUID;

public class TransactionTokenServiceImpl implements TransactionTokenService {

  private static final String SERVICE_PREFIX = "service:";
  private static final Duration LIFETIME = Duration.ofMinutes(5);
  private static final Duration MAX_TRANSACTION = Duration.ofHours(24);

  private final TokenServiceImpl tokens;
  private final AccessTokenService accessTokens;
  private final InstantSource clock;
  private final String issuer;

  public TransactionTokenServiceImpl(TokenServiceImpl tokens, AccessTokenService accessTokens, InstantSource clock,
      String issuer) {
    this.tokens = tokens;
    this.accessTokens = accessTokens;
    this.clock = clock;
    this.issuer = issuer;
  }

  @Override
  public Future<TransactionToken> issue(String accessToken, TransactionContext context) {
    JsonObject request = new JsonObject();
    if (!context.getAddress().isEmpty()) {
      request.put("req_ip", context.getAddress());
    }
    if (!context.getUserAgent().isEmpty()) {
      request.put("user_agent", context.getUserAgent());
    }
    JsonObject claims = createClaims(context.getTransaction()).put("rctx", request).put("tctx", toJson(context.getClaims()));
    if (!context.getScope().isEmpty()) {
      claims.put("scope", context.getScope());
    }
    return accessTokens.getSessionByToken(accessToken).compose(session -> sign(claims
        .put("sub", session.getAccount())
        .put("sid", session.getId())
        .put("auth_time", session.getSignInTime().getEpochSecond())));
  }

  @Override
  public Future<TransactionToken> issueForService(String service) {
    return sign(createClaims("").put("sub", SERVICE_PREFIX + service));
  }

  @Override
  public Future<TransactionToken> renew(String token) {
    return tokens.verifySignature(TYPE, issuer, token).compose(verifiedClaims -> {
      JsonObject claims = verifiedClaims.filter(read -> read.containsKey("sid")).orElseThrow(() -> new StatusException(
          GrpcStatus.UNAUTHENTICATED, "The Transaction Token is not valid, or it is the token of a service."));
      if (Instant.ofEpochSecond(claims.getLong("txn_time")).plus(MAX_TRANSACTION).isBefore(clock.instant())) {
        throw new StatusException(GrpcStatus.UNAUTHENTICATED, "The transaction began more than 24 h ago.");
      }
      return accessTokens.getSession(claims.getString("sid")).compose(_ -> sign(claims));
    });
  }

  @Override
  public Future<User> authenticate(Credentials credentials) {
    return credentials instanceof TokenCredentials token
        ? tokens.verify(TYPE, issuer, token.getToken()).map(this::toUser)
        : Future.failedFuture(new CredentialValidationException("The credentials are not a token."));
  }

  private User toUser(Optional<JsonObject> verifiedClaims) {
    JsonObject claims = verifiedClaims.orElseThrow(() -> new StatusException(GrpcStatus.UNAUTHENTICATED,
        "The Transaction Token is not valid, or it has expired."));
    if (!claims.containsKey("sid")) {
      throw new StatusException(GrpcStatus.UNAUTHENTICATED, "The token of a service cannot act as an account.");
    }
    return User.create(claims);
  }

  private JsonObject createClaims(String transaction) {
    String id = transaction.isEmpty() ? UUID.randomUUID().toString() : transaction;
    return new JsonObject().put("txn", id).put("txn_time", clock.instant().getEpochSecond());
  }

  private JsonObject toJson(Struct claims) {
    try {
      return new JsonObject(JsonFormat.printer().print(claims));
    } catch (InvalidProtocolBufferException | IllegalArgumentException _) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'claims' has a value that JSON does not support.");
    }
  }

  private Future<TransactionToken> sign(JsonObject claims) {
    Instant expireTime = clock.instant().plus(LIFETIME);
    return tokens.sign(TYPE, issuer, expireTime, claims).map(token -> TransactionToken.newBuilder()
        .setToken(token)
        .setExpireTime(Timestamp.newBuilder().setSeconds(expireTime.getEpochSecond()))
        .build());
  }
}
