package dev.cloudeko.backend.collection.internal;

import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.Rule;
import io.vertx.core.Future;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record AccessRule(Set<Rule.Action> actions, String permission, String field, String collection,
    RuleFilter filter) {

  public Future<Decision> decide(RuleScope scope) {
    Decision filterDecision = filter.decide(scope.getSubject());
    if (permission.isEmpty()) {
      return Future.succeededFuture(filterDecision);
    }
    Future<Decision> permissionDecision = field.isEmpty()
        ? scope.decideOnInstallation(permission)
        : scope.decideOnRecord(permission, field, collection);
    return permissionDecision.map(decision -> decision.and(filterDecision));
  }

  public Set<String> getFields() {
    return Stream.concat(filter.getFields().stream(), Stream.of(field).filter(name -> !name.isEmpty())).collect(Collectors
        .toUnmodifiableSet());
  }

  public Optional<ResourceName> findResource(StoredRecord record) {
    if (permission.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(field.isEmpty()
        ? ResourceName.INSTALLATION
        : new ResourceName(collection, record.getText(field)).toValidName());
  }
}
