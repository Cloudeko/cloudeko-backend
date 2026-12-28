package dev.cloudeko.backend.migration.impl;

import dev.cloudeko.backend.collection.internal.Collection;
import dev.cloudeko.backend.collection.internal.ServiceCatalog;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.Schema;
import dev.cloudeko.schema.SchemaException;
import dev.cloudeko.schema.Script;
import dev.cloudeko.schema.ScriptWriter;
import dev.cloudeko.schema.TableName;
import dev.cloudeko.schema.change.Change;
import dev.cloudeko.schema.change.TableChange;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import io.vertx.sqlclient.SqlConnection;
import java.util.ArrayList;
import java.util.List;

class CollectionMigration {

  private final ServiceCatalog previous;
  private final ServiceCatalog next;
  private final Dialect dialect;
  private final List<Change> changes;

  CollectionMigration(ServiceCatalog previous, ServiceCatalog next, Dialect dialect) {
    this.previous = previous;
    this.next = next;
    this.dialect = dialect;
    this.changes = previous.tables().changesTo(next.tables());
    previous.collectionsByName().values().forEach(this::checkSameType);
  }

  Future<Void> checkRecords(SqlConnection connection) {
    Future<Void> work = Future.succeededFuture();
    for (Collection collection : next.collectionsByName().values()) {
      TableName table = getTableName(next.tables(), collection);
      List<TableChange> tableChanges = changes.stream().filter(TableChange.class::isInstance).map(TableChange.class::cast)
          .filter(
              change -> change.table().equals(table))
          .toList();
      if (!tableChanges.isEmpty() && previous.tables().table(table).isPresent()) {
        TableRequirement requirement = new TableRequirement(collection, tableChanges, previous.tables(), next.tables(),
            dialect);
        work = work.compose(_ -> requirement.checkRecords(connection));
      }
    }
    return work;
  }

  List<String> createStatements() {
    List<String> statements = new ArrayList<>();
    previous.collectionsByName().values().forEach(collection -> statements.addAll(createDeleteEventStatements(collection)));
    statements.addAll(createScript().sql());
    return statements;
  }

  private Script createScript() {
    try {
      return new ScriptWriter(dialect, previous.tables(), next.tables()).write(changes).script();
    } catch (SchemaException failure) {
      throw new StatusException(GrpcStatus.FAILED_PRECONDITION, failure.getMessage());
    }
  }

  private List<String> createDeleteEventStatements(Collection collection) {
    Collection nextCollection = next.collectionsByName().get(collection.getName());
    return collection.options().getTriggersList().stream().filter(trigger -> nextCollection == null || !nextCollection.options()
        .getTriggersList().contains(trigger)).map(trigger -> "DELETE FROM backend_event WHERE collection = " + dialect
            .string(collection.getName()) + " AND trigger_name = " + dialect.string(trigger))
        .toList();
  }

  private void checkSameType(Collection collection) {
    Collection nextCollection = next.collectionsByName().get(collection.getName());
    if (nextCollection == null) {
      return;
    }
    if (collection.isAccount() != nextCollection.isAccount()) {
      throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Collection '" + collection.getName() + "' cannot"
          + " change its type. Save a collection with another name instead.");
    }
    if (!collection.options().getParent().equals(nextCollection.options().getParent())) {
      throw new StatusException(GrpcStatus.FAILED_PRECONDITION, "Collection '" + collection.getName() + "' cannot"
          + " change its 'parent'. Save a collection with another name instead.");
    }
  }

  private TableName getTableName(Schema tables, Collection collection) {
    return tables.names().stream().filter(name -> name.name().equals(collection.getTableName())).findFirst()
        .orElseThrow();
  }
}
