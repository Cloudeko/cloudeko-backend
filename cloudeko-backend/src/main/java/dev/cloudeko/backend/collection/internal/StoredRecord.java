package dev.cloudeko.backend.collection.internal;

import com.google.protobuf.Message;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.ParentOptions;
import dev.cloudeko.database.filter.Filter;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record StoredRecord(Collection collection, Message entity) {
  public String getId() {
    return getText(Collection.ID);
  }

  public ResourceName getResourceName() {
    return new ResourceName(collection.getName(), getId());
  }

  public ResourceName getParent() {
    ParentOptions parent = collection.options().getParent();
    return collection.options().hasParent()
        ? new ResourceName(parent.getCollection(), getText(parent.getField()))
        : ResourceName.INSTALLATION;
  }

  public String getEtag() {
    return getText(Collection.ETAG);
  }

  public String getText(String field) {
    return (String) getValue(field);
  }

  public Object getValue(String field) {
    return entity.getField(entity.getDescriptorForType().findFieldByName(field));
  }

  public Set<ResourceName> getResources() {
    Stream<ResourceName> names = collection.isResource()
        ? Stream.of(getResourceName())
        : Stream.empty();
    Set<ResourceName> resources = Stream.concat(names, collection.rules().stream().flatMap(rule -> rule
        .findResource(this).stream())).collect(Collectors.toUnmodifiableSet());
    return resources.isEmpty() ? Set.of(ResourceName.INSTALLATION) : resources;
  }

  public Filter createFilter(List<String> fields) {
    return Filter.and(fields.stream().map(field -> Filter.eq(field, getValue(field))).toList());
  }

  public void checkEtag(String etag) {
    if (!etag.isEmpty() && !etag.equals(getEtag())) {
      throw new StatusException(GrpcStatus.ABORTED, "Record '" + getId() + "' of '" + collection.getName()
          + "' has changed since it was read.");
    }
  }

  public StoredRecord withValue(String field, Object value) {
    return new StoredRecord(collection, entity.toBuilder().setField(entity.getDescriptorForType().findFieldByName(field), value)
        .build());
  }

  public StoredRecord withoutValue(String field) {
    return new StoredRecord(collection, entity.toBuilder().clearField(entity.getDescriptorForType().findFieldByName(field))
        .build());
  }
}
