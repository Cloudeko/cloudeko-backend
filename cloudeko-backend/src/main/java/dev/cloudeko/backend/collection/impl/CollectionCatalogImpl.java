package dev.cloudeko.backend.collection.impl;

import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionSource;
import dev.cloudeko.backend.collection.internal.MutableCollectionCatalog;
import dev.cloudeko.backend.collection.internal.Reference;
import dev.cloudeko.backend.collection.internal.ServiceCatalog;
import dev.cloudeko.backend.collection.internal.ServiceSource;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.schema.Schema;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class CollectionCatalogImpl implements MutableCollectionCatalog {

  private static final Set<String> ACCESS_PERMISSIONS = Set.of("roles.get", "roles.update", "roles.delete", "bindings.get",
      "bindings.create", "bindings.delete");
  private final ServiceCatalog builtInCatalog = new BuiltInCatalog().toServiceCatalog();

  private final String address = "cloudeko-backend.collections." + UUID.randomUUID();
  private final SqlDatabase database;
  private volatile Map<String, ServiceCatalog> catalogsByService = Map.of();

  public CollectionCatalogImpl(SqlDatabase database) {
    this.database = database;
  }

  @Override
  public String getAddress() {
    return address;
  }

  @Override
  public String getRecordAddress(String collection) {
    return address + "." + collection;
  }

  @Override
  public ServiceCatalog compile(String service, ServiceSource source) {
    return new CatalogCompilation(database, service, source).toCatalog();
  }

  @Override
  public void setService(ServiceCatalog collections) {
    Map<String, ServiceCatalog> next = new TreeMap<>(catalogsByService);
    next.put(collections.service(), collections);
    catalogsByService = Collections.unmodifiableMap(next);
  }

  @Override
  public CollectionCatalogImpl withService(ServiceCatalog next) {
    CollectionCatalogImpl copy = new CollectionCatalogImpl(database);
    copy.catalogsByService = catalogsByService;
    copy.setService(next);
    return copy;
  }

  @Override
  public List<Collection> getCollections() {
    return catalogsByService.values().stream().flatMap(collections -> collections.collectionsByName().values()
        .stream()).toList();
  }

  @Override
  public Optional<Collection> findCollection(String name) {
    return getServiceCatalogs().flatMap(
        collections -> Stream.ofNullable(collections.collectionsByName().get(name))).findFirst();
  }

  @Override
  public Collection getCollection(String name) {
    return findCollection(name).orElseThrow(() -> new StatusException(GrpcStatus.NOT_FOUND, "Collection '" + name
        + "' does not exist."));
  }

  @Override
  public Optional<Collection> findAccountCollection() {
    return getCollections().stream().filter(Collection::isAccount).findFirst();
  }

  @Override
  public Collection getAccountCollection() {
    return findAccountCollection().orElseThrow(() -> new StatusException(GrpcStatus.FAILED_PRECONDITION, "There"
        + " is no collection of accounts. Save one first."));
  }

  @Override
  public Set<String> getPermissions() {
    return Stream.concat(ACCESS_PERMISSIONS.stream(), getServiceCatalogs().flatMap(
        collections -> collections.getPermissions().stream())).collect(Collectors.toUnmodifiableSet());
  }

  @Override
  public List<Reference> getReferences(String target) {
    return getServiceCatalogs().flatMap(service -> service.collectionsByName().values().stream())
        .flatMap(collection -> collection.references().stream()).filter(reference -> reference
            .target().equals(target))
        .toList();
  }

  @Override
  public List<Collection> getChildCollections(String parent) {
    return getCollections().stream().filter(collection -> collection.options().getParent().getCollection().equals(parent))
        .toList();
  }

  @Override
  public ServiceCatalog getService(String service) {
    return catalogsByService.getOrDefault(service, new ServiceCatalog(service, new ServiceSource(List.of()), Map.of(),
        Schema.empty()));
  }

  @Override
  public List<CollectionSource> getSources() {
    return catalogsByService.values().stream().flatMap(service -> service.source().collections().stream()).sorted(
        Comparator.comparing(CollectionSource::getName)).toList();
  }

  @Override
  public void checkReferences(ServiceCatalog next) {
    CollectionCatalogImpl otherServices = withService(
        new ServiceCatalog(next.service(), next.source(), Map.of(), next.tables()));
    for (String name : next.collectionsByName().keySet()) {
      otherServices.findCollection(name).ifPresent(collection -> {
        throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Collection '" + name + "' belongs to the service '"
            + collection.service() + "'.");
      });
    }
    CollectionCatalogImpl nextCatalog = withService(next);
    nextCatalog.getCollections().forEach(nextCatalog::checkResources);
    nextCatalog.getCollections().forEach(nextCatalog::checkParents);
    nextCatalog.checkAccountCollections();
  }

  @Override
  public void checkUnused(String name) {
    getCollections().stream().filter(collection -> !collection.getName().equals(name)).filter(collection -> collection
        .getResourceCollections().contains(name)
        || collection.references().stream().anyMatch(reference -> reference.target()
            .equals(name)))
        .findFirst().ifPresent(user -> {
          throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Collection '" + user.getName() + "' refers to"
              + " '" + name
              + "'. Change or delete it first.");
        });
  }

  private Stream<ServiceCatalog> getServiceCatalogs() {
    return Stream.concat(Stream.of(builtInCatalog), catalogsByService.values().stream());
  }

  private void checkResources(Collection collection) {
    for (String name : collection.getResourceCollections()) {
      Optional<Collection> resource = findCollection(name);
      if (resource.isEmpty()) {
        throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Collection '" + collection.getName() + "' of"
            + " the service '"
            + collection.service() + "' refers to the collection '" + name + "', which does not exist.");
      }
      if (!resource.get().isResource()) {
        throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Collection '" + collection.getName() + "' of"
            + " the service '"
            + collection.service() + "' checks permissions on records of '" + name + "', but roles cannot be"
            + " granted on these records.");
      }
    }
  }

  private void checkAccountCollections() {
    List<String> names = getCollections().stream().filter(Collection::isAccount).map(Collection::getName).sorted().toList();
    if (names.size() > 1) {
      throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Only one collection can have the type of"
          + " accounts, but '" + String
              .join("' and '", names)
          + "' have it.");
    }
  }

  private void checkParents(Collection collection) {
    Set<String> names = new HashSet<>();
    Collection current = collection;
    while (current.options().hasParent()) {
      if (!names.add(current.getName())) {
        throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Collection '" + collection.getName()
            + "' has a 'parent' that is under itself.");
      }
      current = getCollection(current.options().getParent().getCollection());
    }
  }
}
