package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.DescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Label;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.Timestamp;
import com.google.protobuf.TimestampProto;
import dev.cloudeko.backend.account.internal.Account;
import dev.cloudeko.backend.api.v1.CollectionFields;
import dev.cloudeko.backend.api.v1.CollectionType;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.backend.api.v1.OptionsProto;
import dev.cloudeko.backend.api.v1.TextType;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionSource;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.IndexOptions;
import dev.cloudeko.schema.protobuf.TableOptions;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

class CollectionFieldSet {

  private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{0,62}");
  private static final int MAX_ACCOUNT_LENGTH = 63;
  private static final int MAX_ETAG_LENGTH = 50;
  private static final int MAX_USERNAME_LENGTH = 100;
  private static final int MAX_EMAIL_LENGTH = 200;

  private final CollectionSource source;
  private final Dialect dialect;
  private final CollectionFields definition;
  private final Map<String, CollectionField<?>> fieldsByName = new LinkedHashMap<>();
  private final DescriptorProto.Builder message = DescriptorProto.newBuilder();

  CollectionFieldSet(CollectionSource source, Dialect dialect) {
    this.source = source;
    this.dialect = dialect;
    this.definition = source.collection().getFields();
    addBuiltInFields(definition.getOptions().getType() == CollectionType.COLLECTION_TYPE_ACCOUNT);
    definition.getFieldsList().forEach(this::addField);
  }

  Map<String, CollectionField<?>> getFieldsByName() {
    return Map.copyOf(fieldsByName);
  }

  FileDescriptorProto toFile() {
    checkCondition(NAME.matcher(source.getName()).matches(), "must have a name of at most 63 characters, which consists"
        + " of lower-case letters, digits, and underscores, and starts with a letter.");
    TableOptions.Builder table = TableOptions.newBuilder();
    definition.getIndexesList().forEach(index -> table.addIndex(IndexOptions.newBuilder().addAllFields(index
        .getFieldsList()).setUnique(index.getUnique())));
    DescriptorProto.Builder descriptor = message.clone().setName(source.getName());
    descriptor.getOptionsBuilder().setExtension(dev.cloudeko.schema.protobuf.OptionsProto.table, table.build()).setExtension(
        OptionsProto.collection, definition.getOptions());
    return FileDescriptorProto.newBuilder().setName(source.getName() + ".proto").setSyntax("proto3").addDependency(
        TimestampProto.getDescriptor().getName()).addMessageType(descriptor).build();
  }

  private void addBuiltInFields(boolean isAccount) {
    TextField id = createTextField(Collection.ID, isAccount ? MAX_ACCOUNT_LENGTH : CollectionField.MAX_ID_LENGTH);
    addField(id, 1, id.toColumnOptions(dialect).setPrimaryKey(true));
    addBuiltInField(createTextField(Collection.ETAG, MAX_ETAG_LENGTH), 2);
    if (isAccount) {
      addBuiltInField(createTextField(Account.USERNAME, MAX_USERNAME_LENGTH), 3);
      addBuiltInField(createTextField(Account.EMAIL, MAX_EMAIL_LENGTH), 4);
      addBuiltInField(new BooleanField(Field.newBuilder().setName("disabled").build()), 5);
    }
  }

  private TextField createTextField(String name, int maxLength) {
    return new TextField(Field.newBuilder().setName(name).setText(TextType.newBuilder().setMaxLength(maxLength)).build());
  }

  private void addBuiltInField(CollectionField<?> field, int number) {
    addField(field, number, field.toColumnOptions(dialect));
  }

  private void addField(Field definition) {
    String name = definition.getName();
    checkCondition(NAME.matcher(name).matches(), "has the field '" + name + "', but the name of a field must have at"
        + " most 63 characters, consist of lower-case letters, digits, and underscores, and start with a letter.");
    checkCondition(!fieldsByName.containsKey(name), "has the field '" + name + "' twice, or it is a field that the"
        + " backend adds itself.");
    CollectionField<?> field = toField(definition);
    FieldDescriptorProto.Builder descriptor = addField(field, source.numbersByField().get(name), field.toColumnOptions(dialect)
        .setNullable(!field.isRequired()));
    if (field.getType() == Type.TYPE_MESSAGE) {
      descriptor.setTypeName("." + Timestamp.getDescriptor().getFullName());
    } else {
      descriptor.setProto3Optional(true).setOneofIndex(message.getOneofDeclCount());
      message.addOneofDeclBuilder().setName("_" + name);
    }
  }

  private CollectionField<?> toField(Field definition) {
    return switch (definition.getTypeCase()) {
      case TEXT -> new TextField(definition);
      case NUMBER -> definition.getNumber().getInteger()
          ? new IntegerField(definition)
          : new DoubleField(definition);
      case BOOLEAN -> new BooleanField(definition);
      case TIME -> new TimeField(definition);
      case SELECT -> new SelectField(definition);
      case RELATION -> new RelationField(definition);
      case JSON -> new JsonField(definition);
      case TYPE_NOT_SET -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + definition.getName()
          + "' has no type.");
    };
  }

  private FieldDescriptorProto.Builder addField(CollectionField<?> field, int number, ColumnOptions.Builder column) {
    fieldsByName.put(field.getName(), field);
    FieldDescriptorProto.Builder descriptor = message.addFieldBuilder().setName(field.getName()).setNumber(number).setType(
        field.getType()).setLabel(Label.LABEL_OPTIONAL);
    descriptor.getOptionsBuilder().setExtension(dev.cloudeko.schema.protobuf.OptionsProto.column, column.build());
    return descriptor;
  }

  private void checkCondition(boolean isValid, String reason) {
    if (!isValid) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '" + source.getName() + "' " + reason);
    }
  }
}
