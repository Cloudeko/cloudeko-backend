package dev.cloudeko.backend.record.internal;

import com.google.protobuf.Any;
import dev.cloudeko.backend.api.v1.CheckPermissionsRequest;
import dev.cloudeko.backend.api.v1.ListRecordsRequest;
import dev.cloudeko.backend.api.v1.ListRecordsResponse;
import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import java.util.List;

/**
 * Reads and writes the records of all collections. The rules of a collection decide which records an account can use,
 * and a service can use all of them. A method fails with {@code PERMISSION_DENIED} when no rule allows the action.
 */
public interface RecordService {

  /**
   * Returns a record in the format of its collection. It fails with {@code NOT_FOUND} when the record does not exist,
   * or when the filter of a rule does not match it.
   */
  Future<Any> get(User user, String collection, String id);

  /**
   * Returns a record as it is in the database, when the rules allow this action on it. It fails like {@link #get}.
   */
  Future<StoredRecord> getStoredRecord(User user, String collection, String id, Rule.Action action);

  /**
   * Lists one page of the records that match the query and that the user can list.
   */
  Future<ListRecordsResponse> list(User user, ListRecordsRequest request);

  /**
   * Counts the records that match the query and that the user can list.
   */
  Future<Long> count(User user, Query query);

  /**
   * Returns the permissions from the request that the user has on a record, or on the installation when the request
   * has no record. A request without permissions returns every one that the user has there.
   */
  Future<List<String>> listPermissions(User user, CheckPermissionsRequest request);

  /**
   * Runs the writes in one transaction, so either all of them are saved or none. The responses have the order of the
   * writes.
   */
  Future<List<WriteResponse>> write(User user, List<Write> writes);

  /**
   * Returns the records that match the query, then one {@code ready} message, and then every change until the stream
   * is closed. The stream fails when the session of the user ends.
   */
  CollectionStream<WatchRecordsResponse> watch(User user, Query query);
}
