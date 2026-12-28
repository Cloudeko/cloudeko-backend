package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.FileDescriptorSet;
import com.google.protobuf.DynamicMessage;
import com.google.protobuf.ExtensionRegistry;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.OptionsProto;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionSource;
import dev.cloudeko.backend.collection.internal.RecordFormat;
import dev.cloudeko.backend.collection.internal.ServiceCatalog;
import dev.cloudeko.backend.collection.internal.ServiceSource;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.schema.Schema;
import dev.cloudeko.schema.SchemaException;
import dev.cloudeko.schema.protobuf.ProtoSchema;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public class CatalogCompilation {

  private final SqlDatabase database;
  private final String service;
  private final ServiceSource source;
  private final ExtensionRegistry extensions = ExtensionRegistry.newInstance();

  public CatalogCompilation(SqlDatabase database, String service, ServiceSource source) {
    this.database = database;
    this.service = service;
    this.source = source;
    OptionsProto.registerAllExtensions(extensions);
    dev.cloudeko.schema.protobuf.OptionsProto.registerAllExtensions(extensions);
  }

  public ServiceCatalog toCatalog() {
    Map<CollectionSource, CollectionFile> files = new LinkedHashMap<>();
    source.collections().forEach(collection -> files.put(collection, readFile(collection)));
    Map<CollectionSource, CollectionMessage> messages = new LinkedHashMap<>();
    files.forEach((collection, file) -> messages.put(collection, file.readMessage()));
    messages.values().forEach(message -> new CollectionCheck(message).check());
    List<Collection> collections = new ArrayList<>();
    messages.forEach((collection, message) -> collections.add(compile(collection, message, files.get(collection),
        messages.values())));
    Set<String> resources = collections.stream().flatMap(collection -> collection.getResourceCollections().stream()).collect(
        Collectors.toSet());
    return new ServiceCatalog(service, source, collections.stream().map(collection -> resources.contains(collection
        .getName()) && !collection.isAccount() ? collection.toResource() : collection).collect(Collectors
            .toUnmodifiableMap(Collection::getName, Function.identity())),
        readTables(collections));
  }

  private CollectionFile readFile(CollectionSource collection) {
    if (collection.getName().isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'name' of a collection is required.");
    }
    return switch (collection.collection().getDefinitionCase()) {
      case FIELDS -> new CollectionFile(collection.getName(), FileDescriptorSet.newBuilder().addFile(new CollectionFieldSet(
          collection, database.getDialect()).toFile()).build());
      case DESCRIPTORS -> new CollectionFile(collection.getName(), readExtensions(collection.collection()
          .getDescriptors()));
      case DEFINITION_NOT_SET -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '" + collection.getName()
          + "' has neither 'fields' nor 'descriptors'.");
    };
  }

  private FileDescriptorSet readExtensions(FileDescriptorSet files) {
    try {
      return FileDescriptorSet.parseFrom(files.toByteString(), extensions);
    } catch (InvalidProtocolBufferException _) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'descriptors' has an option that is not valid.");
    }
  }

  private Collection compile(CollectionSource collection, CollectionMessage message, CollectionFile file,
      java.util.Collection<CollectionMessage> messages) {
    Set<String> targetFields = messages.stream().flatMap(otherMessage -> otherMessage.getReferences().stream())
        .filter(reference -> reference
            .target().equals(message.getName()))
        .flatMap(reference -> reference.targetFields().stream()).collect(Collectors
            .toSet());
    Message prototype = DynamicMessage
        .getDefaultInstance(file.createDescriptor(message.toEntityDefinition(database, service.replace('-', '_'),
            targetFields)));
    RecordFormat format = collection.collection().hasFields()
        ? new JsonRecordFormat(prototype, new CollectionFieldSet(collection, database.getDialect()).getFieldsByName())
        : new MessageRecordFormat(prototype);
    return new Collection(service, prototype, prototype, format, message.getOptions(), message.getRules(),
        message.getReferences(),
        false);
  }

  private Schema readTables(List<Collection> collections) {
    try {
      return database
          .toDatabaseSchema(
              new ProtoSchema().read(collections.stream().map(collection -> collection.getDescriptor().getFile()).toList()));
    } catch (SchemaException | IllegalArgumentException failure) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, failure.getMessage());
    }
  }
}
