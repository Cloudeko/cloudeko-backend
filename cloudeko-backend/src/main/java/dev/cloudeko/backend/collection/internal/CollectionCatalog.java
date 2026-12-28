package dev.cloudeko.backend.collection.internal;

import dev.cloudeko.backend.api.v1.ClientApplication;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The collections of all services. The backend has collections of its own as well, such as the one of the client
 * applications.
 */
public interface CollectionCatalog {

  String BUILT_IN_SERVICE = "cloudeko-backend";
  String CLIENT_APPLICATION = ClientApplication.getDescriptor().getFullName();

  /**
   * Returns the event bus address that gets a message with the names of the collections after each change of them.
   */
  String getAddress();

  /**
   * Returns the event bus address that gets a message with the ids of the records after each write to a collection.
   */
  String getRecordAddress(String collection);

  /**
   * Returns the collections of all services, without the ones of the backend.
   */
  List<Collection> getCollections();

  /**
   * Finds a collection by its name.
   */
  Optional<Collection> findCollection(String name);

  /**
   * Returns a collection by its name. It throws a {@code StatusException} with {@code NOT_FOUND} when the collection
   * does not exist.
   */
  Collection getCollection(String name);

  /**
   * Finds the collection of the accounts. There is at most one.
   */
  Optional<Collection> findAccountCollection();

  /**
   * Returns the collection of the accounts. It throws a {@code StatusException} with {@code FAILED_PRECONDITION} when
   * no service has saved one.
   */
  Collection getAccountCollection();

  /**
   * Returns every permission that a role can have. These are the ones in the rules of the collections, and the ones
   * for roles and bindings.
   */
  Set<String> getPermissions();

  /**
   * Returns the references of all collections to the records of one collection.
   */
  List<Reference> getReferences(String target);

  /**
   * Returns the collections whose records have a record of this collection as their parent.
   */
  List<Collection> getChildCollections(String parent);
}
