package dev.cloudeko.backend.signin.impl;

import com.google.protobuf.util.Timestamps;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.account.internal.SecretCipher;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.storage.internal.ClientApplicationBackend;
import dev.cloudeko.backend.storage.internal.FlowBackend;
import dev.cloudeko.backend.storage.v1.FlowEntity;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.filter.Filter;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.vertx.core.Future;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;

class FlowStore {

  private static final Duration LIFETIME = Duration.ofMinutes(15);

  private final FlowBackend flows;
  private final ClientApplicationBackend clients;
  private final SessionClient sessions;
  private final SecretCipher cipher;
  private final InstantSource clock;

  FlowStore(Database database, SessionClient sessions, SecretCipher cipher, InstantSource clock) {
    this.flows = new FlowBackend(database);
    this.clients = new ClientApplicationBackend(database);
    this.sessions = sessions;
    this.cipher = cipher;
    this.clock = clock;
  }

  Future<Flow> insert(FlowEntity request, List<Challenge> challenges) {
    Instant time = clock.instant();
    FlowEntity.Builder entity = request.toBuilder()
        .setId(Secret.create().value())
        .setRevision(1)
        .setExpireTime(Timestamps.fromMillis(time.plus(LIFETIME).toEpochMilli()));
    challenges.stream().map(Challenge::getProviderUrl).filter(url -> !url.isEmpty()).findFirst().ifPresent(
        url -> entity.setProviderStateHash(new Secret(new QueryStringDecoder(url).parameters().get("state").getFirst())
            .hash()));
    Flow flow = new Flow(entity.build(), challenges);
    return flows.table().returning(flows.delete().where(Filter.lte("expire_time", time)))
        .compose(this::endUnusedSessions)
        .compose(_ -> flows.insert(flow.toEntity(cipher)))
        .map(flow);
  }

  /**
   * Ends the sessions whose tokens no device got, because the browser never returned with the completion code.
   */
  private Future<?> endUnusedSessions(List<FlowEntity> expiredFlows) {
    return Future.join(expiredFlows.stream().filter(FlowEntity::hasEncryptedRefreshToken).map(flow -> sessions.end(flow
        .getSession())).toList());
  }

  Future<Optional<Flow>> find(String id) {
    return flows.first(flows.query().where(Filter.and(Filter.eq("id", id), Filter.gt("expire_time", clock.instant()))))
        .map(flow -> flow.map(entity -> Flow.create(entity, cipher)));
  }

  Future<AuthenticationFlow> save(Flow flow) {
    return flows.replace(flow.toEntity(cipher)).compose(_ -> toMessage(flow));
  }

  Future<AuthenticationFlow> toMessage(Flow flow) {
    FlowEntity entity = flow.entity();
    AuthenticationFlow.Builder message = AuthenticationFlow.newBuilder()
        .setId(entity.getId())
        .setRevision(entity.getRevision())
        .setStatus(Status.valueOf(entity.getStatus()))
        .addAllChallenges(flow.challenges())
        .setExpireTime(entity.getExpireTime());
    return entity.getClient().isEmpty()
        ? Future.succeededFuture(message.build())
        : clients.findById(entity.getClient()).map(client -> message.setClientName(client.map(
            account -> account.getDisplayName().isEmpty() ? account.getId() : account.getDisplayName()).orElse(""))
            .build());
  }
}
