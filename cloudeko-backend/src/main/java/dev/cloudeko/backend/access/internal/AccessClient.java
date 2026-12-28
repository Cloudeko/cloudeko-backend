package dev.cloudeko.backend.access.internal;

import io.vertx.core.Future;
import java.util.List;

public interface AccessClient {
  /**
   * Returns the event bus address that gets a message after each change that can add or remove a permission. This is
   * a change of a role or a binding, or a new or deleted record on which roles can be granted.
   */
  String getAddress();

  /**
   * Checks whether an account has a permission on a resource.
   *
   * @param path the resource, followed by its parent, and so on up to the installation
   */
  Future<Boolean> isAllowed(String account, String permission, List<ResourceName> path);

  /**
   * Lists the resources on which the account has a role with this permission. It does not list what is under them. It
   * fails with {@code RESOURCE_EXHAUSTED} when there are too many.
   */
  Future<List<ResourceName>> listResources(String account, String permission);
}
