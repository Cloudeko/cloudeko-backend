package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.access.internal.ResourceName;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One attempt to run the writes of a call in a transaction.
 *
 * <p>
 * The bindings of a record and the credentials of an account are not in the table of the record, so the transaction
 * cannot create or delete them. They are created before the transaction and added with {@link #addPreparedAccess}.
 * The batch collects the records whose bindings and credentials are no longer used, and {@link RecordTransaction}
 * deletes those when the transaction has ended.
 *
 * <p>
 * {@link #addCreation} fails when nothing was prepared for the record. This happens when the record existed before
 * the transaction, and another call has deleted it since then.
 */
class WriteBatch {

  private final User user;
  private final Instant time;
  private final List<RecordChange> changes = new ArrayList<>();
  private final Set<ResourceName> deletions = new HashSet<>();
  private final Set<ResourceName> preparedAccess = new HashSet<>();
  private final Set<ResourceName> newAccess = new LinkedHashSet<>();
  private final Set<ResourceName> unusedAccess = new LinkedHashSet<>();
  private final List<Supplier<Future<Void>>> completions = new ArrayList<>();
  private boolean isOutdated;

  WriteBatch(User user, Instant time) {
    this.user = user;
    this.time = time;
  }

  User getUser() {
    return user;
  }

  Instant getTime() {
    return time;
  }

  List<RecordChange> getChanges() {
    return List.copyOf(changes);
  }

  void addChange(RecordChange change) {
    changes.add(change);
  }

  void removeChangesFrom(int index) {
    changes.subList(index, changes.size()).clear();
  }

  boolean addDeletion(ResourceName record) {
    return deletions.add(record);
  }

  void addUnusedAccess(ResourceName record) {
    unusedAccess.add(record);
  }

  Set<ResourceName> getUnusedAccess() {
    return Set.copyOf(unusedAccess);
  }

  Set<ResourceName> getUnusedAccessAfterFailure() {
    return Stream.concat(unusedAccess.stream(), newAccess.stream()).collect(Collectors.toUnmodifiableSet());
  }

  void addPreparedAccess(ResourceName record) {
    preparedAccess.add(record);
    unusedAccess.add(record);
  }

  void addCreation(ResourceName record) {
    if (preparedAccess.remove(record)) {
      unusedAccess.remove(record);
      newAccess.add(record);
      return;
    }
    if (deletions.contains(record)) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Record '" + record.id() + "' of '" + record.collection()
          + "' cannot be deleted and created in the same batch.");
    }
    isOutdated = true;
    throw new StatusException(GrpcStatus.ABORTED, "Record '" + record.id() + "' of '" + record.collection()
        + "' was deleted at the same time. Try again.");
  }

  boolean isOutdated() {
    return isOutdated;
  }

  void addCompletion(Supplier<Future<Void>> completion) {
    completions.add(completion);
  }

  List<Supplier<Future<Void>>> getCompletions() {
    return List.copyOf(completions);
  }
}
