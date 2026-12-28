package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.DescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorSet;
import com.google.protobuf.DescriptorProtos.MessageOptions;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.GeneratedMessage.GeneratedExtension;
import dev.cloudeko.backend.api.v1.OptionsProto;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class CollectionFile {

  private final String name;
  private final Map<String, FileDescriptorProto> filesByName;

  CollectionFile(String name, FileDescriptorSet files) {
    this.name = name;
    this.filesByName = files.getFileList().stream().collect(Collectors.toMap(FileDescriptorProto::getName,
        file -> file, (first, _) -> first, LinkedHashMap::new));
  }

  CollectionMessage readMessage() {
    DescriptorProto message = filesByName.values().stream().flatMap(file -> file.getMessageTypeList().stream().flatMap(
        rootMessage -> listMessages(getScope(file), rootMessage))).findFirst().orElseThrow(() -> new StatusException(
            GrpcStatus.INVALID_ARGUMENT, "Field 'descriptors' does not have the message '" + name + "'."));
    checkOption(message, dev.cloudeko.schema.protobuf.OptionsProto.table);
    checkOption(message, OptionsProto.collection);
    return new CollectionMessage(name, message);
  }

  Descriptor createDescriptor(DescriptorProto definition) {
    DescriptorPool pool = new DescriptorPool(filesByName.values().stream().map(file -> replaceDefinition(file, definition))
        .toList());
    return pool.getFiles().stream().flatMap(file -> file.getMessageTypes().stream()).flatMap(this::listDescriptors).filter(
        message -> message.getFullName().equals(name)).findFirst().orElseThrow();
  }

  private Stream<DescriptorProto> listMessages(String scope, DescriptorProto message) {
    String fullName = scope + message.getName();
    return fullName.equals(name)
        ? Stream.of(message)
        : message.getNestedTypeList().stream().flatMap(nestedMessage -> listMessages(fullName + ".", nestedMessage));
  }

  private Stream<Descriptor> listDescriptors(Descriptor message) {
    return Stream.concat(Stream.of(message), message.getNestedTypes().stream().flatMap(this::listDescriptors));
  }

  private FileDescriptorProto replaceDefinition(FileDescriptorProto file, DescriptorProto definition) {
    FileDescriptorProto.Builder copy = file.toBuilder();
    copy.getMessageTypeBuilderList().forEach(message -> replaceDefinition(getScope(file), message, definition));
    return copy.build();
  }

  private void replaceDefinition(String scope, DescriptorProto.Builder message, DescriptorProto definition) {
    String fullName = scope + message.getName();
    if (fullName.equals(name)) {
      message.clear().mergeFrom(definition);
    } else if (message.hasOptions()) {
      message.getOptionsBuilder().clearExtension(dev.cloudeko.schema.protobuf.OptionsProto.table).clearExtension(
          OptionsProto.collection);
    }
    message.getNestedTypeBuilderList().forEach(nestedMessage -> replaceDefinition(fullName + ".", nestedMessage, definition));
  }

  private String getScope(FileDescriptorProto file) {
    return file.getPackage().isEmpty() ? "" : file.getPackage() + ".";
  }

  private void checkOption(DescriptorProto message, GeneratedExtension<MessageOptions, ?> option) {
    if (!message.getOptions().hasExtension(option)) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Message '" + name + "' has no option '" + option
          .getDescriptor().getFullName() + "', which a collection requires.");
    }
  }
}
