package dev.cloudeko.backend.access.impl;

import com.google.protobuf.util.Timestamps;
import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.iam.authentication.v1.AuthenticateRequest;
import dev.cloudeko.iam.authentication.v1.AuthenticationGrpcClient;
import dev.cloudeko.iam.authentication.v1.EndSessionRequest;
import dev.cloudeko.iam.authentication.v1.ExtendSessionRequest;
import dev.cloudeko.iam.authentication.v1.GetSessionRequest;
import dev.cloudeko.iam.authentication.v1.ListSessionsRequest;
import dev.cloudeko.iam.authentication.v1.RefreshSessionRequest;
import dev.cloudeko.iam.authentication.v1.TokenSet;
import io.vertx.core.Future;
import io.vertx.core.eventbus.DeliveryOptions;
import io.vertx.core.eventbus.EventBus;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

class SessionClientImpl extends IamClient implements SessionClient {

  private static final String PREFIX = "sessions/";
  private static final char COOKIE_SEPARATOR = '.';

  private final AuthenticationGrpcClient authentication;
  private final EventBus eventBus;

  SessionClientImpl(AuthenticationGrpcClient authentication, EventBus eventBus) {
    this.authentication = authentication;
    this.eventBus = eventBus;
  }

  @Override
  public String getAddress(String id) {
    return "cloudeko-backend.session." + id;
  }

  void handleEnd(dev.cloudeko.iam.authentication.v1.Session session) {
    eventBus.publish(getAddress(getId(session.getName())), null, new DeliveryOptions().setLocalOnly(true));
  }

  @Override
  public Future<Session> authenticate(String accessToken) {
    AuthenticateRequest request = AuthenticateRequest.newBuilder().setAccessToken(accessToken).build();
    return authentication.authenticate(request)
        .map(principal -> new Session(getId(principal.getSession()), AccountName.create(principal.getAccount()).id(),
            Instant.ofEpochMilli(Timestamps.toMillis(principal.getSignInTime())), principal.getSessionLabelsMap()))
        .recover(failure -> failAuthentication(failure, "The access token is not valid, or its session has ended."));
  }

  @Override
  public Future<Tokens> refresh(String refreshToken, Device device) {
    RefreshSessionRequest request = RefreshSessionRequest.newBuilder()
        .setRefreshToken(refreshToken)
        .putAllLabels(toLabels(device))
        .build();
    return authentication.refreshSession(request).map(this::toTokens).recover(
        failure -> failAuthentication(failure, "The refresh token is not valid, or its session has ended."));
  }

  @Override
  public Future<Optional<Session>> find(String id) {
    GetSessionRequest request = GetSessionRequest.newBuilder().setSubject(SYSTEM).setName(PREFIX + id).build();
    return authentication.getSession(request)
        .map(session -> Optional.of(new Session(id, AccountName.create(session.getAccount()).id(), Instant.ofEpochMilli(
            Timestamps.toMillis(session.getCreateTime())), session.getLabelsMap())))
        .recover(failure -> hasStatus(failure, GrpcStatus.PERMISSION_DENIED)
            ? Future.succeededFuture(Optional.empty())
            : Future.failedFuture(failure));
  }

  @Override
  public Future<Optional<Session>> findByCookie(Secret cookie) {
    int separator = cookie.value().indexOf(COOKIE_SEPARATOR);
    if (separator < 1) {
      return Future.succeededFuture(Optional.empty());
    }
    byte[] hash = hash(cookie).getBytes(StandardCharsets.UTF_8);
    return find(cookie.value().substring(0, separator))
        .map(match -> match.filter(session -> MessageDigest.isEqual(hash, session.labels().getOrDefault(Session.COOKIE, "")
            .getBytes(StandardCharsets.UTF_8))))
        .compose(match -> match.isEmpty()
            ? Future.succeededFuture(match)
            : extend(match.get().id(), Map.of()).map(match));
  }

  @Override
  public Future<Secret> createCookie(String id) {
    Secret cookie = new Secret(id + COOKIE_SEPARATOR + Secret.create().value());
    return extend(id, Map.of(Session.COOKIE, hash(cookie))).map(cookie);
  }

  @Override
  public Future<Void> setClient(String id, String client, String scope) {
    return extend(id, Map.of(Session.CLIENT, client, Session.SCOPE, scope, Session.ADDRESS, "", Session.USER_AGENT, ""));
  }

  @Override
  public Future<List<dev.cloudeko.backend.api.v1.Session>> listByAccount(String account) {
    ListSessionsRequest request = ListSessionsRequest.newBuilder()
        .setSubject(SYSTEM)
        .setAccount(new AccountName(account).toString())
        .build();
    return authentication.listSessions(request).map(response -> response.getSessionsList().stream().map(this::toMessage)
        .toList()).recover(failure -> hasStatus(failure, GrpcStatus.PERMISSION_DENIED)
            ? Future.succeededFuture(List.of())
            : Future.failedFuture(failure));
  }

  @Override
  public Future<Void> end(String id) {
    EndSessionRequest request = EndSessionRequest.newBuilder().setSubject(SYSTEM).setName(PREFIX + id).build();
    return ignoreStatus(GrpcStatus.NOT_FOUND, ignoreStatus(GrpcStatus.PERMISSION_DENIED, authentication.endSession(
        request)));
  }

  @Override
  public Future<Void> endByAccount(String account) {
    return listByAccount(account)
        .compose(sessions -> Future.join(sessions.stream().map(session -> end(session.getId())).toList()))
        .mapEmpty();
  }

  @Override
  public Tokens toTokens(TokenSet tokens) {
    return Tokens.newBuilder()
        .setAccessToken(tokens.getAccessToken())
        .setExpireTime(tokens.getAccessTokenExpireTime())
        .setRefreshToken(tokens.getRefreshToken())
        .setSession(getId(tokens.getSession()))
        .build();
  }

  private String getId(String name) {
    return name.substring(PREFIX.length());
  }

  private String hash(Secret cookie) {
    return Base64.getEncoder().encodeToString(cookie.hash().toByteArray());
  }

  private Future<Void> extend(String id, Map<String, String> labels) {
    return authentication.extendSession(ExtendSessionRequest.newBuilder()
        .setSubject(SYSTEM)
        .setName(PREFIX + id)
        .putAllLabels(labels)
        .build()).mapEmpty();
  }

  private dev.cloudeko.backend.api.v1.Session toMessage(dev.cloudeko.iam.authentication.v1.Session session) {
    Map<String, String> labels = session.getLabelsMap();
    Device device = Device.newBuilder()
        .setAddress(labels.getOrDefault(Session.ADDRESS, ""))
        .setUserAgent(labels.getOrDefault(Session.USER_AGENT, ""))
        .build();
    dev.cloudeko.backend.api.v1.Session.Builder message = dev.cloudeko.backend.api.v1.Session.newBuilder()
        .setId(getId(session.getName()))
        .setAccount(AccountName.create(session.getAccount()).id())
        .setCreateTime(session.getCreateTime())
        .setExpireTime(Collections.min(List.of(session.getIdleExpireTime(), session.getExpireTime()), Timestamps
            .comparator()))
        .setLastSeenTime(session.getRefreshTime())
        .setClient(labels.getOrDefault(Session.CLIENT, ""));
    if (!device.equals(Device.getDefaultInstance())) {
      message.setDevice(device);
    }
    return message.build();
  }

  private <T> Future<T> failAuthentication(Throwable failure, String message) {
    boolean isAuthenticationFailure = failure instanceof InvalidStatusException && !hasStatus(failure, GrpcStatus.INTERNAL)
        && !hasStatus(failure, GrpcStatus.UNAVAILABLE);
    return Future.failedFuture(isAuthenticationFailure ? new StatusException(GrpcStatus.UNAUTHENTICATED, message) : failure);
  }
}
