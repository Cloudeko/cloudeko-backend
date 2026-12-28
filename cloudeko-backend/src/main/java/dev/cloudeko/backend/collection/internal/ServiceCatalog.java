package dev.cloudeko.backend.collection.internal;

import dev.cloudeko.schema.Schema;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record ServiceCatalog(String service, ServiceSource source, Map<String, Collection> collectionsByName,
    Schema tables) {

  public Set<String> getPermissions() {
    return collectionsByName.values().stream().flatMap(collection -> collection.getPermissions().stream()).collect(Collectors
        .toUnmodifiableSet());
  }

  public Set<String> getChangedCollectionNames(ServiceCatalog other) {
    Set<CollectionSource> unchangedSources = new HashSet<>(source.collections());
    unchangedSources.retainAll(other.source.collections());
    return Stream.concat(source.collections().stream(), other.source.collections().stream()).filter(
        collection -> !unchangedSources.contains(collection)).map(CollectionSource::getName)
        .collect(Collectors.toUnmodifiableSet());
  }

  public ServiceCatalog withTables(Schema schema) {
    return new ServiceCatalog(service, source, collectionsByName, schema);
  }
}
