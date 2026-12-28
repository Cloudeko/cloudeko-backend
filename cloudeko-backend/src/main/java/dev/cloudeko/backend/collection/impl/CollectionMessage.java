package dev.cloudeko.backend.collection.impl;

import com.google.protobuf.DescriptorProtos.DescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto.Type;
import dev.cloudeko.aip.aip160.InvalidFilterException;
import dev.cloudeko.backend.account.internal.Account;
import dev.cloudeko.backend.api.v1.CollectionOptions;
import dev.cloudeko.backend.api.v1.CollectionType;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.AccessRule;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.Reference;
import dev.cloudeko.backend.collection.internal.RuleFilter;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.schema.protobuf.Action;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.ForeignKeyOptions;
import dev.cloudeko.schema.protobuf.IndexOptions;
import dev.cloudeko.schema.protobuf.OptionsProto;
import dev.cloudeko.schema.protobuf.TableForeignKeyOptions;
import dev.cloudeko.schema.protobuf.TableOptions;
import dev.cloudeko.schema.protobuf.TextColumn;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class CollectionMessage {

  private static final Map<String, String> CASE_SENSITIVE_COLLATIONS = Map.of("mariadb", "utf8mb4_bin", "sqlserver",
      "Latin1_General_100_BIN2");

  private static final List<String> IDENTIFIERS = List.of(Account.USERNAME, Account.EMAIL);
  private final String name;
  private final DescriptorProto message;
  private final TableOptions table;
  private final CollectionOptions options;

  CollectionMessage(String name, DescriptorProto message) {
    this.name = name;
    this.message = message;
    TableOptions tableOptions = message.getOptions().getExtension(OptionsProto.table);
    this.table = tableOptions.getName().isEmpty()
        ? tableOptions.toBuilder().setName(toSnakeCase(message.getName())).build()
        : tableOptions;
    this.options = message.getOptions().getExtension(dev.cloudeko.backend.api.v1.OptionsProto.collection);
  }

  String getName() {
    return name;
  }

  TableOptions getTable() {
    return table;
  }

  CollectionOptions getOptions() {
    return options;
  }

  boolean isAccount() {
    return options.getType() == CollectionType.COLLECTION_TYPE_ACCOUNT;
  }

  List<FieldDescriptorProto> getFields() {
    return message.getFieldList();
  }

  ColumnOptions getColumn(FieldDescriptorProto field) {
    return field.getOptions().getExtension(OptionsProto.column);
  }

  List<Reference> getReferences() {
    List<Reference> references = new ArrayList<>();
    for (FieldDescriptorProto field : message.getFieldList()) {
      if (getColumn(field).hasForeignKey()) {
        ForeignKeyOptions key = getColumn(field).getForeignKey();
        String targetField = key.getField().isEmpty() ? Collection.ID : key.getField();
        references.add(new Reference(name, List.of(field.getName()), key.getMessage(), List.of(targetField), toDeletion(
            key.getOnDelete())));
      }
    }
    for (TableForeignKeyOptions key : table.getForeignKeyList()) {
      List<String> targetFields = key.getReferencesList().isEmpty() ? List.of(Collection.ID) : key.getReferencesList();
      references.add(new Reference(name, key.getFieldsList(), key.getMessage(), targetFields, toDeletion(key
          .getOnDelete())));
    }
    return List.copyOf(references);
  }

  List<AccessRule> getRules() {
    return options.getRuleList().stream().map(this::toAccessRule).toList();
  }

  private AccessRule toAccessRule(Rule rule) {
    String target = rule.getField().isEmpty() || !rule.getCollection().isEmpty()
        ? rule.getCollection()
        : findTarget(rule.getField()).orElseThrow(() -> new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '"
            + name + "' must set 'rule.collection', because the field '" + rule.getField() + "' is not a relation."));
    try {
      return new AccessRule(Set.copyOf(rule.getActionsList()), rule.getPermission(), rule.getField(), target,
          new RuleFilter(rule.getFilter()));
    } catch (InvalidFilterException failure) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '" + name + "' has the filter '" + rule
          .getFilter() + "' in a rule, which is not valid: " + failure.getMessage() + ".");
    }
  }

  private Optional<String> findTarget(String field) {
    return field.equals(Collection.ID)
        ? Optional.of(name)
        : getReferences().stream().filter(reference -> reference.fields().equals(List.of(field)) && reference.targetFields()
            .equals(List.of(Collection.ID))).map(Reference::target).findFirst();
  }

  DescriptorProto toEntityDefinition(SqlDatabase database, String namespace, Set<String> identifierFields) {
    DescriptorProto.Builder copy = message.toBuilder();
    TableOptions.Builder tableOptions = database.withNamespace(table, namespace).toBuilder();
    if (isAccount()) {
      Set<List<String>> unique = Stream.concat(message.getFieldList().stream().filter(field -> getColumn(field).getUnique())
          .map(field -> List.of(field.getName())),
          table.getIndexList().stream().filter(IndexOptions::getUnique).map(
              index -> List.copyOf(index.getFieldsList())))
          .collect(Collectors.toSet());
      IDENTIFIERS.stream().filter(field -> !unique.contains(List.of(field))).forEach(field -> tableOptions.addIndex(
          IndexOptions.newBuilder().addFields(field).setUnique(true)));
    }
    tableOptions.getForeignKeyBuilderList().forEach(key -> key.setOnDelete(toDatabaseAction(key.getOnDelete())));
    copy.getOptionsBuilder().setExtension(OptionsProto.table, tableOptions.build());
    Set<String> identifiers = new HashSet<>(identifierFields);
    identifiers.addAll(List.of(Collection.ID, options.getParent().getField()));
    getReferences().forEach(reference -> identifiers.addAll(reference.fields()));
    options.getRuleList().forEach(rule -> identifiers.add(rule.getField()));
    if (isAccount()) {
      identifiers.addAll(IDENTIFIERS);
    }
    for (FieldDescriptorProto.Builder field : copy.getFieldBuilderList()) {
      ColumnOptions.Builder column = getColumn(field.build()).toBuilder();
      if (column.hasForeignKey()) {
        column.getForeignKeyBuilder().setOnDelete(toDatabaseAction(column.getForeignKey().getOnDelete()));
      }
      if (identifiers.contains(field.getName()) && field.getType() == Type.TYPE_STRING) {
        setCaseSensitiveCollation(column);
      }
      if (isAccount() && IDENTIFIERS.contains(field.getName())) {
        column.setNullable(true);
        if (!field.getProto3Optional()) {
          field.setProto3Optional(true).setOneofIndex(copy.getOneofDeclCount());
          copy.addOneofDeclBuilder().setName("_" + field.getName());
        }
      }
      if (!column.build().equals(ColumnOptions.getDefaultInstance())) {
        field.getOptionsBuilder().setExtension(OptionsProto.column, column.build());
      }
    }
    return copy.build();
  }

  private String toSnakeCase(String text) {
    String words = text.replaceAll("([a-z0-9])([A-Z])", "$1_$2").replaceAll("([A-Z])([A-Z][a-z])", "$1_$2");
    return words.toLowerCase(Locale.ROOT);
  }

  private void setCaseSensitiveCollation(ColumnOptions.Builder column) {
    if (column.hasText() || column.getTypeCase() == ColumnOptions.TypeCase.TYPE_NOT_SET) {
      TextColumn.Builder text = column.getTextBuilder();
      CASE_SENSITIVE_COLLATIONS.forEach((dialect, collation) -> {
        if (!text.containsCollation(dialect)) {
          text.putCollation(dialect, collation);
        }
      });
    }
  }

  private Reference.Deletion toDeletion(Action action) {
    return switch (action) {
      case ACTION_CASCADE -> Reference.Deletion.CASCADE;
      case ACTION_SET_NULL -> Reference.Deletion.UNSET;
      default -> Reference.Deletion.REJECT;
    };
  }

  private Action toDatabaseAction(Action action) {
    return toDeletion(action) == Reference.Deletion.REJECT ? action : Action.ACTION_UNSPECIFIED;
  }
}
