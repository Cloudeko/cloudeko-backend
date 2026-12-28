package dev.cloudeko.backend.permission.impl;

import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.collection.internal.Decision;
import dev.cloudeko.backend.collection.internal.RuleScope;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;

/**
 * Decides whether an account can use one record.
 *
 * @param recordResource the closest resource on which a role for this record can exist. This is the record itself, or its
 * parent when the record is new
 */
record RecordScope(PermissionServiceImpl permissions, User user, StoredRecord record, ResourceName recordResource)
    implements RuleScope {

  @Override
  public String getSubject() {
    return user.subject();
  }

  @Override
  public Future<Decision> decideOnInstallation(String permission) {
    return permissions.decide(user, permission, ResourceName.INSTALLATION);
  }

  @Override
  public Future<Decision> decideOnRecord(String permission, String field, String collection) {
    ResourceName resource = new ResourceName(collection, record.getText(field)).toValidName();
    return permissions.decide(user, permission, resource.equals(record.getResourceName()) ? recordResource : resource);
  }
}
