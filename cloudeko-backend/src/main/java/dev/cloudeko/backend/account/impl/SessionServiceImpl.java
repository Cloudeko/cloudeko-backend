package dev.cloudeko.backend.account.impl;

import dev.cloudeko.backend.access.internal.AccountClient;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.account.internal.Session;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.storage.internal.SessionBackend;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.eventbus.DeliveryOptions;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;

public class SessionServiceImpl implements SessionService {

  private static final System.Logger LOGGER = System.getLogger(SessionServiceImpl.class.getName());

  private final Vertx vertx;
  private final SessionBackend sessions;
  private final AccountClient client;
  private final InstantSource clock;

  public SessionServiceImpl(Vertx vertx, Database database, AccountClient client, InstantSource clock,
      Duration expiryPeriod) {
    this.vertx = vertx;
    this.sessions = new SessionBackend(database);
    this.client = client;
    this.clock = clock;
    vertx.setPeriodic(expiryPeriod.toMillis(), _ -> delete(Filter.lte("expire_time", clock.instant())).onFailure(
        failure -> LOGGER.log(Level.WARNING, "The expired sessions cannot be deleted.", failure)));
  }

  @Override
  public String getAddress(String id) {
    return "cloudeko-backend.session." + id;
  }

  @Override
  public Future<Void> create(String account, String id) {
    return sessions.insert(Session.create(id, account, clock.instant()).entity()).mapEmpty();
  }

  @Override
  public Future<Optional<Session>> find(String id) {
    return find(Filter.eq("id", id));
  }

  @Override
  public Future<Optional<Session>> findByCookie(Secret secret) {
    return find(Filter.eq("cookie_hash", secret.hash())).compose(session -> session.isEmpty()
        ? Future.succeededFuture(session)
        : extend(session.get()).map(session));
  }

  @Override
  public Future<Void> setCookie(String id, Secret secret) {
    return sessions.updateById(id, session -> session.set("cookie_hash", secret.hash())).mapEmpty();
  }

  @Override
  public Future<Void> extend(Session session) {
    return sessions.update(session.withNewExpireTime(clock.instant()).entity(), "expire_time").mapEmpty();
  }

  @Override
  public Future<List<Session>> listByAccount(String account) {
    return sessions.listByAccount(account).map(entities -> entities.stream().map(Session::new).toList());
  }

  @Override
  public Future<Void> end(String id) {
    return client.endSession(id).compose(_ -> delete(Filter.eq("id", id)));
  }

  @Override
  public Future<Void> endByAccount(String account) {
    return sessions.listByAccount(account)
        .compose(entities -> Future.join(entities.stream().map(session -> end(session.getId()))
            .toList()))
        .mapEmpty();
  }

  private Future<Optional<Session>> find(Filter filter) {
    return sessions.first(sessions.query().where(Filter.and(filter, Filter.gt("expire_time", clock.instant())))).map(
        entity -> entity.map(Session::new));
  }

  private Future<Void> delete(Filter filter) {
    return sessions.table().returning(sessions.delete().where(filter)).onSuccess(entities -> entities.forEach(
        session -> vertx.eventBus().publish(getAddress(session.getId()), null, new DeliveryOptions().setLocalOnly(true))))
        .mapEmpty();
  }
}
