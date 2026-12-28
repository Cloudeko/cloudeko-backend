package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.AnyProto;
import com.google.protobuf.DescriptorProtos;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.Descriptors.DescriptorValidationException;
import com.google.protobuf.Descriptors.FileDescriptor;
import com.google.protobuf.DurationProto;
import com.google.protobuf.EmptyProto;
import com.google.protobuf.FieldMaskProto;
import com.google.protobuf.StructProto;
import com.google.protobuf.TimestampProto;
import com.google.protobuf.WrappersProto;
import dev.cloudeko.backend.api.v1.OptionsProto;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

class DescriptorPool {

  private static final List<FileDescriptor> BUILT_IN_FILES = List.of(DescriptorProtos.getDescriptor(), AnyProto
      .getDescriptor(), DurationProto.getDescriptor(), EmptyProto.getDescriptor(), FieldMaskProto.getDescriptor(),
      StructProto.getDescriptor(), TimestampProto.getDescriptor(), WrappersProto.getDescriptor(), OptionsProto
          .getDescriptor(),
      dev.cloudeko.schema.protobuf.OptionsProto.getDescriptor());

  private final Map<String, FileDescriptorProto> filesByName;
  private final Map<String, FileDescriptor> descriptorsByName = new LinkedHashMap<>();
  private final Set<String> filesInProgress = new HashSet<>();

  DescriptorPool(List<FileDescriptorProto> files) {
    this.filesByName = files.stream().collect(Collectors.toMap(FileDescriptorProto::getName, file -> file,
        (first, _) -> first, LinkedHashMap::new));
  }

  List<FileDescriptor> getFiles() {
    return filesByName.keySet().stream().map(name -> getFile(name, "")).toList();
  }

  private FileDescriptor getFile(String name, String importingFile) {
    Optional<FileDescriptor> builtInFile = BUILT_IN_FILES.stream().filter(file -> file.getName().equals(name)).findFirst();
    if (builtInFile.isPresent()) {
      return builtInFile.get();
    }
    FileDescriptorProto file = filesByName.get(name);
    if (file == null) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "File '" + importingFile + "' imports '" + name
          + "', which 'descriptors' does not have.");
    }
    FileDescriptor fileDescriptor = descriptorsByName.get(name);
    if (fileDescriptor != null) {
      return fileDescriptor;
    }
    if (!filesInProgress.add(name)) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "File '" + name + "' imports itself.");
    }
    FileDescriptor descriptor = createFile(file);
    descriptorsByName.put(name, descriptor);
    return descriptor;
  }

  private FileDescriptor createFile(FileDescriptorProto file) {
    FileDescriptor[] imports = file.getDependencyList().stream().map(dependency -> getFile(dependency, file.getName()))
        .toArray(FileDescriptor[]::new);
    try {
      return FileDescriptor.buildFrom(file, imports);
    } catch (DescriptorValidationException failure) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "File '" + file.getName() + "' is not valid: " + failure
          .getMessage());
    }
  }
}
