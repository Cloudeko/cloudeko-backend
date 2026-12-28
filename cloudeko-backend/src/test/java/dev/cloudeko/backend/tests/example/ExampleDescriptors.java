package dev.cloudeko.backend.tests.example;

import com.google.protobuf.DescriptorProtos.DescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorSet;
import com.google.protobuf.Descriptors.FileDescriptor;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.TextFormat;
import dev.cloudeko.backend.api.v1.Collection;
import dev.cloudeko.backend.api.v1.CollectionOptions;
import dev.cloudeko.backend.api.v1.OptionsProto;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.TableOptions;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;

public abstract class ExampleDescriptors {

  private final FileDescriptor source;
  private final FileDescriptorProto.Builder file;

  protected ExampleDescriptors(FileDescriptor source) {
    this.source = source;
    this.file = source.toProto().toBuilder();
  }

  public ExampleDescriptors changeFile(Consumer<FileDescriptorProto.Builder> change) {
    change.accept(file);
    return this;
  }

  public ExampleDescriptors changeMessage(String name, Consumer<DescriptorProto.Builder> change) {
    change.accept(file.getMessageTypeBuilderList().stream().filter(message -> message.getName().equals(name))
        .findFirst().orElseThrow());
    return this;
  }

  public ExampleDescriptors changeField(String message, String name, Consumer<FieldDescriptorProto.Builder> change) {
    return changeMessage(message, builder -> change.accept(builder.getFieldBuilderList().stream().filter(field -> field
        .getName().equals(name)).findFirst().orElseThrow()));
  }

  public ExampleDescriptors changeColumn(String message, String name, Consumer<ColumnOptions.Builder> change) {
    return changeField(message, name, field -> {
      ColumnOptions.Builder column = field.getOptions().getExtension(dev.cloudeko.schema.protobuf.OptionsProto.column)
          .toBuilder();
      change.accept(column);
      field.getOptionsBuilder().setExtension(dev.cloudeko.schema.protobuf.OptionsProto.column, column.build());
    });
  }

  public ExampleDescriptors changeTable(String message, Consumer<TableOptions.Builder> change) {
    return changeMessage(message, builder -> {
      TableOptions.Builder table = builder.getOptions().getExtension(dev.cloudeko.schema.protobuf.OptionsProto.table)
          .toBuilder();
      change.accept(table);
      builder.getOptionsBuilder().setExtension(dev.cloudeko.schema.protobuf.OptionsProto.table, table.build());
    });
  }

  public ExampleDescriptors collection(String message, Consumer<CollectionOptions.Builder> change) {
    return changeMessage(message, builder -> {
      CollectionOptions.Builder collection = builder.getOptions().getExtension(OptionsProto.collection).toBuilder();
      change.accept(collection);
      builder.getOptionsBuilder().setExtension(OptionsProto.collection, collection.build());
    });
  }

  public ExampleDescriptors withoutMessage(String name) {
    int index = IntStream.range(0, file.getMessageTypeCount()).filter(i -> file.getMessageType(i).getName().equals(
        name)).findFirst().orElseThrow();
    return changeFile(file -> file.removeMessageType(index));
  }

  public ExampleDescriptors withoutField(String message, String name) {
    return changeMessage(message, builder -> {
      int index = IntStream.range(0, builder.getFieldCount()).filter(i -> builder.getField(i).getName().equals(name))
          .findFirst().orElseThrow();
      builder.removeField(index);
    });
  }

  public ExampleDescriptors movePackage(String packageName) {
    String oldScope = file.getPackage() + ".";
    String newScope = packageName + ".";
    changeFile(file -> file.setName(packageName + ".proto").setPackage(packageName));
    for (DescriptorProto.Builder message : file.getMessageTypeBuilderList()) {
      message.getFieldBuilderList().stream().filter(field -> field.hasTypeName())
          .forEach(field -> field.setTypeName(field.getTypeName().replace(oldScope,
              newScope)));
      List<String> names = message.getFieldList().stream().map(FieldDescriptorProto::getName).toList();
      names.forEach(name -> changeColumn(message.getName(), name, column -> {
        if (column.hasForeignKey()) {
          column.getForeignKeyBuilder().setMessage(column.getForeignKey().getMessage().replace(oldScope, newScope));
        }
      }));
      message.getOptionsBuilder().setExtension(OptionsProto.collection, moveNames(message.getOptions().getExtension(
          OptionsProto.collection), oldScope, newScope));
    }
    return this;
  }

  public List<Collection> toCollections() {
    Map<String, FileDescriptorProto> files = new LinkedHashMap<>();
    addImports(source, files);
    return toCollections(FileDescriptorSet.newBuilder().addAllFile(files.values()).addFile(file).build());
  }

  public List<Collection> toCollectionsWithoutImports() {
    return toCollections(FileDescriptorSet.newBuilder().addFile(file).build());
  }

  private List<Collection> toCollections(FileDescriptorSet descriptors) {
    return file.getMessageTypeList().stream().map(message -> parse(Collection.newBuilder().setName(file.getPackage() + "."
        + message.getName()).setDescriptors(descriptors).build())).toList();
  }

  private Collection parse(Collection collection) {
    try {
      return Collection.parseFrom(collection.toByteString());
    } catch (InvalidProtocolBufferException failure) {
      throw new AssertionError(failure);
    }
  }

  private CollectionOptions moveNames(CollectionOptions options, String oldScope, String newScope) {
    try {
      return TextFormat.parse(TextFormat.printer().printToString(options).replace(oldScope, newScope),
          CollectionOptions.class);
    } catch (TextFormat.ParseException failure) {
      throw new AssertionError(failure);
    }
  }

  private void addImports(FileDescriptor file, Map<String, FileDescriptorProto> files) {
    for (FileDescriptor dependency : file.getDependencies()) {
      addImports(dependency, files);
      files.put(dependency.getName(), dependency.toProto());
    }
  }
}
