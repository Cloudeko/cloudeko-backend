package dev.cloudeko.backend.permission.impl;

import dev.cloudeko.backend.access.internal.AccessClient;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.AccessRule;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.Decision;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.RuleScope;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.backend.connection.internal.ServiceName;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.permission.internal.PermissionService;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class PermissionServiceImpl implements PermissionService {

  private final AccessClient access;
  private final Database database;
  private final SqlDatabase sqlDatabase;
  private final CollectionCatalog catalog;
  private final InstantSource clock;

  public PermissionServiceImpl(AccessClient access, Database database, SqlDatabase sqlDatabase, CollectionCatalog catalog,
      InstantSource clock) {
    this.access = access;
    this.database = database;
    this.sqlDatabase = sqlDatabase;
    this.catalog = catalog;
    this.clock = clock;
  }

  @Override
  public Future<Filter> createListFilter(User user, Collection collection, Rule.Action action, String text) {
    return decide(user, collection, action, new ListScope(this, user, collection, text));
  }

  @Override
  public Future<Filter> createRecordFilter(User user, StoredRecord record, Rule.Action action) {
    return decide(user, record.collection(), action, new RecordScope(this, user, record, record.getResourceName()));
  }

  @Override
  public Future<Filter> createNewRecordFilter(User user, StoredRecord record, Rule.Action action) {
    return decide(user, record.collection(), action, new RecordScope(this, user, record, record.getParent()));
  }

  @Override
  public Future<Void> checkPermissions(User user, List<String> permissions, ResourceName resource) {
    return Future.all(permissions.stream().map(permission -> decide(user, permission, resource).map(Decision::toFilter))
        .toList()).mapEmpty();
  }

  @Override
  public Future<List<String>> listPermissions(User user, List<String> permissions, Set<ResourceName> resources) {
    return Future.all(permissions.stream().map(permission -> Future.all(resources.stream().map(
        resource -> isAllowed(user, permission, resource)).toList()).map(decisions -> decisions.<Boolean> list().contains(
            true)))
        .toList()).map(
            results -> IntStream.range(0, permissions.size()).filter(results::<Boolean> resultAt).mapToObj(permissions::get)
                .toList());
  }

  Future<Decision> decide(User user, String permission, ResourceName resource) {
    return isAllowed(user, permission, resource).map(isAllowed -> isAllowed
        ? new Decision.EveryRecord()
        : new Decision.NoRecord("Account '" + user.subject() + "' does not have the permission '" + permission + "'"
            + " on '" + resource + "'."));
  }

  Future<Boolean> isAllowed(User user, String permission, ResourceName resource) {
    return user.principal().containsKey(ServiceName.CLAIM)
        ? Future.succeededFuture(true)
        : listPath(resource).compose(path -> path.isEmpty()
            ? Future.succeededFuture(false)
            : access.isAllowed(user.subject(), permission, path));
  }

  Future<AllowedResources> listAllowedResources(User user, String permission) {
    return access.listResources(user.subject(), permission).map(resources -> new AllowedResources(Set.copyOf(resources),
        database, sqlDatabase, catalog, clock.instant()));
  }

  Collection getCollection(String name) {
    return catalog.getCollection(name);
  }

  private Future<List<ResourceName>> listPath(ResourceName resource) {
    if (resource.equals(ResourceName.INSTALLATION)) {
      return Future.succeededFuture(List.of(resource));
    }
    Optional<Collection> collection = catalog.findCollection(resource.collection()).filter(Collection::isResource);
    if (collection.isEmpty() || !resource.isValid()) {
      return Future.succeededFuture(List.of());
    }
    RecordBackend records = new RecordBackend(collection.get(), database);
    return records.findUnexpired(resource.id(), clock.instant()).compose(record -> record.isEmpty()
        ? Future.succeededFuture(List.of())
        : listPath(record.get().getParent()).map(path -> path.isEmpty()
            ? path
            : Stream.concat(Stream.of(resource), path.stream()).toList()));
  }

  private Future<Filter> decide(User user, Collection collection, Rule.Action action, RuleScope scope) {
    if (user.principal().containsKey(ServiceName.CLAIM)) {
      return Future.succeededFuture(Decision.EVERY_RECORD);
    }
    List<AccessRule> rules = collection.getRules(action);
    if (rules.isEmpty()) {
      return Future.failedFuture(new StatusException(GrpcStatus.PERMISSION_DENIED, "Collection '" + collection.getName()
          + "' has no rule for the action '" + action + "', so only a service can do this."));
    }
    return Future.all(rules.stream().map(rule -> rule.decide(scope)).toList()).map(decisions -> decisions.<Decision> list()
        .stream().reduce(Decision::or).orElseThrow().toFilter());
  }
}
