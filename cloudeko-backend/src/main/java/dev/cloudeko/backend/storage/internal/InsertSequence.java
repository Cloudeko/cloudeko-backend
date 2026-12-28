package dev.cloudeko.backend.storage.internal;

import dev.cloudeko.data.Table;
import io.vertx.core.Future;
import java.util.List;

record InsertSequence<E>(Table<E> table) {
  private static final int MAX_ENTITIES = 100;

  Future<Void> insert(List<E> entities) {
    Future<Void> work = Future.succeededFuture();
    for (int start = 0; start < entities.size(); start += MAX_ENTITIES) {
      List<E> part = entities.subList(start, Math.min(entities.size(), start + MAX_ENTITIES));
      work = work.compose(_ -> table.execute(part, null)).mapEmpty();
    }
    return work;
  }
}
