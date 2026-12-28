package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

abstract class AccountHandler<Request, Response> extends UnaryHandler<Request, Response> {

  private final RecordService records;
  private final CollectionCatalog catalog;
  private final AccountAdministration accounts;

  AccountHandler(RecordService records, CollectionCatalog catalog, AccountAdministration accounts) {
    this.records = records;
    this.catalog = catalog;
    this.accounts = accounts;
  }

  protected AccountAdministration getAccountAdministration() {
    return accounts;
  }

  protected Future<Void> checkManager(String id) {
    return records.getStoredRecord(getUser(), catalog.getAccountCollection().getName(), id, Rule.Action.MANAGE).mapEmpty();
  }
}
