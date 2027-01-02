package dev.cloudeko.backend.openid.impl;

import com.google.protobuf.ByteString;
import com.google.protobuf.util.Timestamps;
import com.nimbusds.oauth2.sdk.AuthorizationCode;
import com.nimbusds.oauth2.sdk.AuthorizationSuccessResponse;
import com.nimbusds.oauth2.sdk.ResponseMode;
import com.nimbusds.oauth2.sdk.id.Issuer;
import com.nimbusds.oauth2.sdk.id.State;
import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.signin.internal.SignInRequest.BrowserSignIn;
import dev.cloudeko.backend.storage.internal.AuthorizationCodeBackend;
import dev.cloudeko.backend.storage.v1.AuthorizationCodeEntity;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Optional;

public class AuthorizationCodeServiceImpl implements AuthorizationCodeService {

  private static final Duration LIFETIME = Duration.ofSeconds(60);
  private static final Duration ACCESS_TOKEN_LIFETIME = Duration.ofHours(1);

  private final Database database;
  private final AuthorizationCodeBackend codes;
  private final InstantSource clock;
  private final Issuer issuer;

  public AuthorizationCodeServiceImpl(Database database, InstantSource clock, String issuer) {
    this.database = database;
    this.codes = new AuthorizationCodeBackend(database);
    this.clock = clock;
    this.issuer = new Issuer(issuer);
  }

  @Override
  public Future<AuthorizationSuccessResponse> issue(BrowserSignIn request, Session session) {
    Secret code = Secret.create();
    Instant time = clock.instant();
    AuthorizationCodeEntity entity = AuthorizationCodeEntity.newBuilder()
        .setCodeHash(code.hash())
        .setClient(request.client())
        .setAccount(session.account())
        .setSession(session.id())
        .setRedirectUrl(request.redirectUrl())
        .setScope(request.scope())
        .setNonce(request.nonce())
        .setCodeChallenge(request.codeChallenge())
        .setExpireTime(Timestamps.fromMillis(time.plus(LIFETIME).toEpochMilli()))
        .build();
    return codes.execute(codes.delete().where(Filter.lte("expire_time", time)))
        .compose(_ -> codes.insert(entity))
        .map(_ -> new AuthorizationSuccessResponse(URI.create(request.redirectUrl()), new AuthorizationCode(code.value()),
            null, State.parse(request.state()), issuer, ResponseMode.QUERY));
  }

  @Override
  public Future<Optional<AuthorizationCodeEntity>> redeem(Secret code) {
    Instant time = clock.instant();
    Filter filter = Filter.and(Filter.eq("code_hash", code.hash()), Filter.eq("redeemed", false), Filter.gt(
        "expire_time", time));
    return database.transaction(_ -> codes.returning(codes.update()
        .set("redeemed", true)
        .set("expire_time", time.plus(ACCESS_TOKEN_LIFETIME))
        .where(filter)).compose(
            entities -> entities.isEmpty()
                ? codes.deleteById(code.hash()).map(Optional.empty())
                : Future.succeededFuture(Optional.of(entities.getFirst()))));
  }

  @Override
  public Future<Boolean> isAccessTokenValid(ByteString codeHash) {
    return codes.findById(codeHash).map(Optional::isPresent);
  }
}
