package dev.cloudeko.backend.client;

import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorSet;
import com.google.protobuf.Descriptors.FileDescriptor;
import com.google.protobuf.Message;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The definition of a collection whose records are messages from a proto file. The option
 * {@code cloudeko.backend.v1.collection} of the message defines the rules, and its fields define the table.
 *
 * <p>
 * {@link CollectionCatalog#save(Message...)} creates this definition from a message, so most programs do not need this
 * class.
 *
 * @see Collection
 */
public class MessageCollection implements CollectionDefinition {

  private final dev.cloudeko.backend.api.v1.Collection definition;

  public MessageCollection(Message prototype) {
    Map<String, FileDescriptorProto> filesByName = new LinkedHashMap<>();
    addFile(prototype.getDescriptorForType().getFile(), filesByName);
    this.definition = dev.cloudeko.backend.api.v1.Collection.newBuilder()
        .setName(prototype.getDescriptorForType().getFullName())
        .setDescriptors(FileDescriptorSet.newBuilder().addAllFile(filesByName.values()))
        .build();
  }

  public MessageCollection(dev.cloudeko.backend.api.v1.Collection definition) {
    if (!definition.hasDescriptors()) {
      throw new IllegalArgumentException("Collection '" + definition.getName() + "' has no message.");
    }
    this.definition = definition;
  }

  @Override
  public String getName() {
    return definition.getName();
  }

  /**
   * Returns the descriptors that define the message: those of its own proto file and of every file that it imports.
   *
   * @return the descriptors
   */
  public FileDescriptorSet getDescriptors() {
    return definition.getDescriptors();
  }

  @Override
  public dev.cloudeko.backend.api.v1.Collection toProtobuf() {
    return definition;
  }

  private void addFile(FileDescriptor file, Map<String, FileDescriptorProto> filesByName) {
    if (filesByName.containsKey(file.getName())) {
      return;
    }
    file.getDependencies().forEach(dependency -> addFile(dependency, filesByName));
    filesByName.put(file.getName(), file.toProto());
  }
}
