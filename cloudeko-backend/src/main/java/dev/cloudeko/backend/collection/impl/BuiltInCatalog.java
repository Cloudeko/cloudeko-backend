package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.ServiceCatalog;
import dev.cloudeko.backend.collection.internal.ServiceSource;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import dev.cloudeko.schema.Schema;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class BuiltInCatalog {

  ServiceCatalog toServiceCatalog() {
    Stream<Collection> collections = Stream.of(
        createCollection(ClientApplication.getDefaultInstance(), ClientApplicationEntity.getDefaultInstance()));
    return new ServiceCatalog(CollectionCatalog.BUILT_IN_SERVICE, new ServiceSource(List.of()),
        collections.collect(Collectors.toUnmodifiableMap(
            Collection::getName, Function.identity())),
        Schema.empty());
  }

  private Collection createCollection(Message prototype, Message entityPrototype) {
    CollectionMessage message = new CollectionMessage(prototype.getDescriptorForType().getFullName(), prototype
        .getDescriptorForType().toProto());
    return new Collection(CollectionCatalog.BUILT_IN_SERVICE, prototype, entityPrototype, new MessageRecordFormat(prototype),
        message.getOptions(), message
            .getRules(),
        List.of(), false);
  }
}
