package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.account.internal.Account;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.core.Future;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

class AccountStore extends AccessStore {

  private final BindingClient bindings;
  private final AccountAdministration administration;

  AccountStore(RecordBackend records, StoreCatalog stores, BindingClient bindings, AccountAdministration administration) {
    super(records, stores);
    this.bindings = bindings;
    this.administration = administration;
  }

  @Override
  String createId() {
    return "account-" + UUID.randomUUID();
  }

  @Override
  StoredRecord withDefaults(StoredRecord values) {
    StoredRecord record = super.withDefaults(values);
    for (String field : List.of(Account.USERNAME, Account.EMAIL)) {
      String text = record.getText(field).toLowerCase(Locale.ROOT);
      record = text.isEmpty() ? record.withoutValue(field) : record.withValue(field, text);
    }
    return record;
  }

  @Override
  Future<Void> createAccess(StoredRecord record, String password) {
    Account.create(record).checkValid();
    return deleteAccess(record.getId()).compose(_ -> administration.create(record.getId(), password));
  }

  @Override
  Future<Void> deleteAccess(String id) {
    return bindings.listByAccount(id).compose(bindings::delete).compose(_ -> administration.delete(id));
  }

  @Override
  Future<List<StoredRecord>> updateWithRules(WriteBatch batch, List<StoredRecord> storedRecords, ChangeSet changes) {
    for (String field : List.of(Account.USERNAME, Account.EMAIL)) {
      changes.findText(field).map(text -> text.toLowerCase(Locale.ROOT)).ifPresent(text -> {
        if (text.isEmpty()) {
          changes.unset(field);
        } else {
          changes.set(field, text);
        }
      });
    }
    List<StoredRecord> changedAccounts = storedRecords.stream()
        .filter(record -> !Account.create(changes.applyTo(record)).equals(
            Account.create(record)))
        .toList();
    WriteAccess access = createWriteAccess(batch);
    return Future.all(changedAccounts.stream().map(record -> access.createRecordFilter(record, Rule.Action.MANAGE).compose(
        rule -> access.checkRules(rule, Rule.Action.MANAGE, List.of(record)))).toList()).compose(_ -> super.updateWithRules(
            batch, storedRecords, changes));
  }

  @Override
  Future<List<StoredRecord>> update(WriteBatch batch, List<StoredRecord> storedRecords, ChangeSet changes) {
    for (StoredRecord record : storedRecords) {
      Account account = Account.create(changes.applyTo(record));
      account.checkValid();
      if (account.isDisabled() && !Account.create(record).isDisabled()) {
        batch.addCompletion(() -> administration.endSessions(record.getId()));
      }
    }
    return super.update(batch, storedRecords, changes);
  }
}
