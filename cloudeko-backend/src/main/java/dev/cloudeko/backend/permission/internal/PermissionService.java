package dev.cloudeko.backend.permission.internal;

import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import java.util.List;
import java.util.Set;

public interface PermissionService {

  /**
   * Returns the filter that limits a list to the records that the user can use for this action.
   *
   * @param text the filter of the call. When it selects a single resource, only the permission on that one is checked
   */
  Future<Filter> createListFilter(User user, Collection collection, Rule.Action action, String text);

  /**
   * Returns the filter that a single record must match, so that the user can use it for this action.
   */
  Future<Filter> createRecordFilter(User user, StoredRecord record, Rule.Action action);

  /**
   * Returns the filter that a new record must match, so that the user can use it for this action. A role on the record
   * itself does not count, because nobody can have one yet.
   */
  Future<Filter> createNewRecordFilter(User user, StoredRecord record, Rule.Action action);

  /**
   * Checks that the user has all of these permissions on a resource. It fails with {@code PERMISSION_DENIED} when one
   * is missing.
   */
  Future<Void> checkPermissions(User user, List<String> permissions, ResourceName resource);

  /**
   * Returns the permissions from the list that the user has on at least one of the resources.
   */
  Future<List<String>> listPermissions(User user, List<String> permissions, Set<ResourceName> resources);
}
