package dev.cloudeko.backend.account.impl;

import dev.cloudeko.backend.account.internal.Account;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Locale;
import java.util.Optional;

public class AccountServiceImpl implements AccountService {

  private final Database database;
  private final CollectionCatalog catalog;

  public AccountServiceImpl(Database database, CollectionCatalog catalog) {
    this.database = database;
    this.catalog = catalog;
  }

  @Override
  public Future<Optional<Account>> find(String id) {
    return find(Collection.ID, id);
  }

  @Override
  public Future<Account> get(String id) {
    return find(id).map(account -> account.orElseThrow(() -> new StatusException(GrpcStatus.NOT_FOUND, "Account '" + id
        + "' does not exist.")));
  }

  @Override
  public Future<Optional<Account>> findByIdentifier(String identifier) {
    String text = identifier.strip().toLowerCase(Locale.ROOT);
    return find(text.contains("@") ? Account.EMAIL : Account.USERNAME, text);
  }

  private Future<Optional<Account>> find(String field, String text) {
    Optional<Collection> collection = catalog.findAccountCollection();
    if (collection.isEmpty()) {
      return Future.succeededFuture(Optional.empty());
    }
    RecordBackend records = new RecordBackend(collection.get(), database);
    return records.first(records.query().where(Filter.eq(field, text))).map(entity -> entity.map(records::toStoredRecord).map(
        Account::create));
  }
}
