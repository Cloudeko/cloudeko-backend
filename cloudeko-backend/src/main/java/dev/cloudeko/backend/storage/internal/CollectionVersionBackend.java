package dev.cloudeko.backend.storage.internal;

import dev.cloudeko.backend.storage.v1.CollectionVersionEntity;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.Direction;
import dev.cloudeko.database.Query;
import dev.cloudeko.database.expression.Expression;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.util.List;
import java.util.Optional;

public record CollectionVersionBackend(Database database) implements Backend<CollectionVersionEntity, Void> {

  @Override
  public CollectionVersionEntity prototype() {
    return CollectionVersionEntity.getDefaultInstance();
  }

  public Future<List<String>> listServices() {
    return table().rows(query().select("service", Expression.column("service")).groupBy("service")).map(rows -> rows
        .stream().map(row -> row.getString("service")).toList());
  }

  public Future<Optional<CollectionVersionEntity>> findLast(String service) {
    return first(createVersionQuery(service));
  }

  public Future<Optional<CollectionVersionEntity>> findLastComplete(String service) {
    return list(createVersionQuery(service)).map(versions -> versions.stream().filter(version -> version
        .getStatementCount() == version.getStatementTotal()).findFirst());
  }

  public Future<Void> deleteVersion(CollectionVersionEntity version) {
    return execute(delete().where(Filter.and(Filter.eq("service", version.getService()), Filter.eq("version", version
        .getVersion())))).mapEmpty();
  }

  private Query createVersionQuery(String service) {
    return query().where(Filter.eq("service", service)).orderBy("version", Direction.DESC);
  }
}
