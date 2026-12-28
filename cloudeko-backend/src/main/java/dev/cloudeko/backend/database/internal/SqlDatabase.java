package dev.cloudeko.backend.database.internal;

import dev.cloudeko.data.Driver;
import dev.cloudeko.database.filter.Filter;
import dev.cloudeko.schema.Dialect;
import dev.cloudeko.schema.Schema;
import dev.cloudeko.schema.protobuf.TableOptions;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.SqlConnection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The database of the backend. It has everything that differs between the supported databases, so the rest of the
 * code is the same for all of them.
 */
public interface SqlDatabase {
  int MAX_POOL_SIZE = 16;

  /**
   * Returns the scheme of the database URL, such as {@code postgresql}. The folder with the migrations for the
   * database has the same name.
   */
  String getScheme();

  /**
   * Returns the URL of the database. It has no user and no password.
   */
  String getUrl();

  /**
   * Creates a pool of connections to the database.
   */
  Pool createPool(Vertx vertx);

  /**
   * Creates the driver with which Cloudeko Data runs its statements.
   */
  Driver createDriver();

  /**
   * Returns the dialect in which Cloudeko Schema writes its statements.
   */
  Dialect getDialect();

  /**
   * Returns the statements that lock the migrations, so that two processes cannot change the tables at the same time.
   * The list is empty when the database requires no lock.
   */
  List<String> getLockStatements();

  /**
   * Returns the statements that release the lock of {@link #getLockStatements()}.
   */
  List<String> getUnlockStatements();

  /**
   * Returns the statement that creates the table of completed migrations when it does not exist.
   */
  String getMigrationTableStatement();

  /**
   * Returns whether a transaction can include changes of tables. If not, a migration that stopped continues after its
   * last statement.
   */
  boolean hasTransactionalTables();

  /**
   * Runs the work in a transaction on this connection. The transaction is rolled back when the work fails.
   */
  Future<Void> withTransaction(SqlConnection connection, Supplier<Future<Void>> work);

  /**
   * Splits the statements of a migration into the ones before, in, and after its transaction.
   */
  default TableScript toTableScript(List<String> statements) {
    return new TableScript(List.of(), statements, List.of());
  }

  /**
   * Returns a table in a namespace, which is a schema of the database, or a prefix of the table name when the
   * database has no schemas.
   */
  TableOptions withNamespace(TableOptions table, String namespace);

  /**
   * Returns the tables with the changes that this database requires.
   */
  default Schema toDatabaseSchema(Schema tables) {
    return tables;
  }

  /**
   * Creates a filter for the rows whose column has one of the values. It also works for thousands of values.
   */
  default Filter createInFilter(String column, List<String> values) {
    return Filter.in(column, values);
  }

  /**
   * Finds the constraint that a failed write has violated. Returns an empty optional when the write failed for
   * another reason.
   */
  Optional<Violation> findViolation(Throwable failure);
}
