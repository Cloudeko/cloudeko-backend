package dev.cloudeko.backend.collection.internal;

import io.vertx.core.Future;

/**
 * The account for which a rule is checked, and the records that the call uses. A rule can require a permission, and
 * where the account must have it depends on the rule.
 */
public interface RuleScope {

  /**
   * Returns the id of the account.
   */
  String getSubject();

  /**
   * Checks a permission on the installation. The decision is the same for every record.
   */
  Future<Decision> decideOnInstallation(String permission);

  /**
   * Checks a permission on the records to which a field refers. The decision is positive for a record when the
   * account has the permission on the record of {@code collection} whose id is in {@code field}.
   */
  Future<Decision> decideOnRecord(String permission, String field, String collection);
}
