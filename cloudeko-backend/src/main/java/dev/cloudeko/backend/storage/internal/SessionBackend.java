package dev.cloudeko.backend.storage.internal;

import dev.cloudeko.backend.storage.v1.SessionEntity;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.util.List;

public record SessionBackend(Database database) implements Backend<SessionEntity, String> {

  @Override
  public SessionEntity prototype() {
    return SessionEntity.getDefaultInstance();
  }

  public Future<List<SessionEntity>> listByAccount(String account) {
    return list(query().where(Filter.eq("account", account)).orderBy("sign_in_time"));
  }
}
