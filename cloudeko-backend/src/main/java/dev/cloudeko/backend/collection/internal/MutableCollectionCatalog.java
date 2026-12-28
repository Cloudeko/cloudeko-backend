package dev.cloudeko.backend.collection.internal;

import java.util.List;

/**
 * The catalog for changes of the collections. A change compiles the new source of a service, checks it against the
 * collections of the other services, and sets it after the tables have changed.
 */
public interface MutableCollectionCatalog extends CollectionCatalog {

  /**
   * Compiles the source of a service to its collections and tables. The catalog does not change. It throws a
   * {@code StatusException} with {@code INVALID_ARGUMENT} when the source is not valid. Do not call it on the event
   * loop, because it can take long.
   */
  ServiceCatalog compile(String service, ServiceSource source);

  /**
   * Checks the collections of a service together with the ones of all other services. It throws a
   * {@code StatusException} with {@code FAILED_PRECONDITION} when a collection belongs to another service, refers to
   * one that does not exist, or is a second one for accounts.
   */
  void checkReferences(ServiceCatalog next);

  /**
   * Checks that no other collection refers to this one, and throws a {@code StatusException} with
   * {@code FAILED_PRECONDITION} when one does.
   */
  void checkUnused(String name);

  /**
   * Returns the collections of a service. There are none when the service has not saved any.
   */
  ServiceCatalog getService(String service);

  /**
   * Replaces the collections of a service.
   */
  void setService(ServiceCatalog next);

  /**
   * Returns a copy of the catalog with other collections for one service.
   */
  CollectionCatalog withService(ServiceCatalog next);

  /**
   * Returns the sources of the collections of all services, sorted by name.
   */
  List<CollectionSource> getSources();
}
