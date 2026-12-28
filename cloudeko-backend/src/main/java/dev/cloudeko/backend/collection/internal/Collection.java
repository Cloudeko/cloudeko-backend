package dev.cloudeko.backend.collection.internal;

import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.CollectionOptions;
import dev.cloudeko.backend.api.v1.CollectionType;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.schema.protobuf.IndexOptions;
import dev.cloudeko.schema.protobuf.OptionsProto;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record Collection(String service, Message prototype, Message entityPrototype, RecordFormat format,
    CollectionOptions options, List<AccessRule> rules, List<Reference> references,
    boolean isResource) {

  public static final String ID = "id";
  public static final String ETAG = "etag";

  public String getName() {
    return getDescriptor().getFullName();
  }

  public Descriptor getDescriptor() {
    return prototype.getDescriptorForType();
  }

  public String getTableName() {
    return getDescriptor().getOptions().getExtension(OptionsProto.table).getName();
  }

  public int getMaxIdLength() {
    return entityPrototype.getDescriptorForType().findFieldByName(ID).getOptions().getExtension(OptionsProto.column)
        .getText().getLength();
  }

  public List<AccessRule> getRules(Rule.Action action) {
    return rules.stream().filter(rule -> rule.actions().contains(action)).toList();
  }

  public Set<String> getPermissions() {
    return Stream.concat(options.getPermissionsList().stream(), rules.stream().map(
        AccessRule::permission).filter(permission -> !permission.isEmpty())).collect(Collectors.toUnmodifiableSet());
  }

  public Set<String> getResourceCollections() {
    Stream<String> ruleCollections = rules.stream().map(AccessRule::collection).filter(name -> !name.isEmpty());
    Stream<String> parentCollections = options.hasParent() ? Stream.of(getName(), options.getParent().getCollection())
        : Stream.of();
    return Stream.concat(ruleCollections, parentCollections).collect(Collectors.toUnmodifiableSet());
  }

  public List<List<String>> getUniqueFields() {
    Stream<List<String>> columns = getDescriptor().getFields().stream().filter(field -> field.getOptions().getExtension(
        OptionsProto.column).getUnique()).map(field -> List.of(field.getName()));
    Stream<List<String>> indexes = getDescriptor().getOptions().getExtension(OptionsProto.table).getIndexList().stream()
        .filter(IndexOptions::getUnique).map(index -> List.copyOf(index.getFieldsList()));
    return Stream.concat(columns, indexes).toList();
  }

  public boolean isAccount() {
    return options.getType() == CollectionType.COLLECTION_TYPE_ACCOUNT;
  }

  public Collection toResource() {
    return new Collection(service, prototype, entityPrototype, format, options, rules, references, true);
  }
}
