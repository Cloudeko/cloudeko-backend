package dev.cloudeko.backend.collection.internal;

import dev.cloudeko.backend.storage.v1.ServiceDefinition;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record ServiceSource(List<CollectionSource> collections) {

  public ServiceSource {
    collections = collections.stream().sorted(Comparator.comparing(CollectionSource::getName)).toList();
  }

  public static ServiceSource create(ServiceDefinition definition) {
    return new ServiceSource(definition.getCollectionsList().stream().map(CollectionSource::create).toList());
  }

  public ServiceSource withCollections(List<dev.cloudeko.backend.api.v1.Collection> changes) {
    Map<String, CollectionSource> next = new HashMap<>();
    collections.forEach(collection -> next.put(collection.getName(), collection));
    for (dev.cloudeko.backend.api.v1.Collection change : changes) {
      next.merge(change.getName(), CollectionSource.create(change), (collection, _) -> collection.withCollection(change));
    }
    return new ServiceSource(List.copyOf(next.values()));
  }

  public ServiceSource withoutCollection(String name) {
    List<CollectionSource> otherCollections = collections.stream().filter(collection -> !collection.getName().equals(name))
        .toList();
    if (otherCollections.size() == collections.size()) {
      throw new StatusException(GrpcStatus.NOT_FOUND, "The service has no collection '" + name + "'.");
    }
    return new ServiceSource(otherCollections);
  }

  public ServiceDefinition toDefinition() {
    return ServiceDefinition.newBuilder().addAllCollections(collections.stream().map(CollectionSource::toDefinition)
        .toList()).build();
  }
}
