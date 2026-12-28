package dev.cloudeko.backend.record.impl;

import com.google.protobuf.Any;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.JsonRecord;
import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.permission.internal.PermissionService;
import dev.cloudeko.backend.storage.internal.ClientSecretBackend;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import dev.cloudeko.data.Database;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class StoreCatalog {
  private final Database database;
  private final SqlDatabase sqlDatabase;
  private final CollectionCatalog collections;
  private final PermissionService permissions;
  private final BindingClient bindings;
  private final AccountAdministration administration;
  private final ClientSecretBackend secrets;
  private final Map<String, RecordStore> storesByCollection = new ConcurrentHashMap<>();

  public StoreCatalog(Database database, SqlDatabase sqlDatabase, CollectionCatalog collections,
      PermissionService permissions, BindingClient bindings, AccountAdministration administration) {
    this.database = database;
    this.sqlDatabase = sqlDatabase;
    this.collections = collections;
    this.permissions = permissions;
    this.bindings = bindings;
    this.administration = administration;
    this.secrets = new ClientSecretBackend(database);
  }

  Database getDatabase() {
    return database;
  }

  SqlDatabase getSqlDatabase() {
    return sqlDatabase;
  }

  CollectionCatalog getCollections() {
    return collections;
  }

  PermissionService getPermissions() {
    return permissions;
  }

  RecordStore getStore(String name) {
    Collection collection = collections.getCollection(name);
    return storesByCollection.compute(name, (_, store) -> store != null && store.getCollection() == collection
        ? store
        : createStore(new RecordBackend(collection, database)));
  }

  RecordStore getStore(Any message) {
    if (message.getTypeUrl().isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'record' is required.");
    }
    return getStore(getCollectionName(message));
  }

  String getCollectionName(Any message) {
    if (!message.is(JsonRecord.class)) {
      return message.getTypeUrl().substring(message.getTypeUrl().lastIndexOf('/') + 1);
    }
    try {
      return message.unpack(JsonRecord.class).getCollection();
    } catch (InvalidProtocolBufferException _) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "The record is not a valid 'JsonRecord'.");
    }
  }

  private RecordStore createStore(RecordBackend records) {
    return switch (records.getCollection().entityPrototype()) {
      case ClientApplicationEntity _ -> new ClientApplicationStore(records, this, secrets);
      case Message _ when records.getCollection().isAccount() -> new AccountStore(records, this, bindings, administration);
      case Message _ when records.getCollection().isResource() -> new ResourceStore(records, this, bindings);
      default -> new RecordStore(records, this);
    };
  }
}
