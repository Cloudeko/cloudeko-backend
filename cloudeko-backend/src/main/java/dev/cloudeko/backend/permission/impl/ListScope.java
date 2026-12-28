package dev.cloudeko.backend.permission.impl;

import dev.cloudeko.aip.aip160.Filter.And;
import dev.cloudeko.aip.aip160.Filter.Condition;
import dev.cloudeko.aip.aip160.Filter.Restriction;
import dev.cloudeko.aip.aip160.Filter.StringLiteral;
import dev.cloudeko.aip.aip160.Operator;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.Decision;
import dev.cloudeko.backend.collection.internal.RuleScope;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Decides which records of a list an account can read. When the filter of the call selects a single resource, as
 * {@code project = "ledger"} does, only the permission on this one is checked. Otherwise, all resources on which the
 * account has the permission are looked up.
 */
class ListScope implements RuleScope {

  private final PermissionServiceImpl permissions;
  private final User user;
  private final Collection collection;
  private final Map<String, String> textsByField = new HashMap<>();

  ListScope(PermissionServiceImpl permissions, User user, Collection collection, String filter) {
    this.permissions = permissions;
    this.user = user;
    this.collection = collection;
    if (!filter.isBlank()) {
      Condition condition = Filter.of(filter).parsed().condition();
      List<Condition> conditions = condition instanceof And and ? and.operands() : List.of(condition);
      conditions.forEach(this::addFieldText);
    }
  }

  @Override
  public String getSubject() {
    return user.subject();
  }

  @Override
  public Future<Decision> decideOnInstallation(String permission) {
    return permissions.decide(user, permission, ResourceName.INSTALLATION);
  }

  @Override
  public Future<Decision> decideOnRecord(String permission, String field, String target) {
    return permissions.isAllowed(user, permission, ResourceName.INSTALLATION).compose(isAllowed -> isAllowed
        ? Future.succeededFuture(new Decision.EveryRecord())
        : createReferenceFilter(permission, field, target).map(Decision.MatchingRecords::new));
  }

  private void addFieldText(Condition condition) {
    if (condition instanceof Restriction restriction && restriction.operator() == Operator.EQUALS && restriction
        .value() instanceof StringLiteral literal && !literal.wildcards()) {
      textsByField.putIfAbsent(String.join(".", restriction.fieldPath().segments()), literal.value());
    }
  }

  private Future<Filter> createReferenceFilter(String permission, String field, String target) {
    String id = textsByField.get(field);
    if (id != null) {
      return permissions.isAllowed(user, permission, new ResourceName(target, id)).map(isAllowed -> isAllowed
          ? Filter.eq(field, id)
          : Filter.in(field, List.of()));
    }
    boolean isRecordId = field.equals(Collection.ID) && target.equals(collection.getName());
    return permissions.listAllowedResources(user, permission).compose(resources -> isRecordId
        ? resources.createRecordFilter(collection)
        : resources.createReferenceFilter(field, permissions.getCollection(target)));
  }
}
