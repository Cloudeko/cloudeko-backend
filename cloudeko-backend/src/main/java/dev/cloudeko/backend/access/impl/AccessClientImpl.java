package dev.cloudeko.backend.access.impl;

import static dev.cloudeko.backend.access.impl.AccessModel.ACCOUNT;
import static dev.cloudeko.backend.access.impl.AccessModel.ALLOWS;
import static dev.cloudeko.backend.access.impl.AccessModel.PARENT;
import static dev.cloudeko.backend.access.impl.AccessModel.PERMISSION;
import static dev.cloudeko.backend.access.impl.AccessModel.RECORD;

import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import dev.cloudeko.backend.access.internal.AccessClient;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.openfga.openfga.v1.TupleKey;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;

class AccessClientImpl implements AccessClient {
  static final int MAX_LISTED_RESOURCES = 10_000;
  static final Duration LIST_DEADLINE = Duration.ofSeconds(20);
  private final OpenFgaStore store;

  AccessClientImpl(OpenFgaStore store) {
    this.store = store;
  }

  @Override
  public String getAddress() {
    return store.getAddress();
  }

  @Override
  public Future<Boolean> isAllowed(String account, String permission, List<ResourceName> path) {
    TupleKey tuple = toTuple(path.getFirst(), ALLOWS, ACCOUNT + ":" + account);
    List<TupleKey> parents = IntStream.range(1, path.size()).mapToObj(i -> toTuple(path.get(i - 1), PARENT, RECORD + ":"
        + path.get(i))).toList();
    return store.isAllowed(tuple, parents, toContext(permission));
  }

  @Override
  public Future<List<ResourceName>> listResources(String account, String permission) {
    long start = System.nanoTime();
    return store.listObjects(RECORD, ALLOWS, ACCOUNT + ":" + account, toContext(permission)).compose(names -> {
      if (names.size() >= MAX_LISTED_RESOURCES) {
        return Future.failedFuture(new StatusException(GrpcStatus.RESOURCE_EXHAUSTED, "Account '" + account
            + "' has the permission '" + permission + "' on " + MAX_LISTED_RESOURCES
            + " records or more. List the records of one resource."));
      }
      if (System.nanoTime() - start >= LIST_DEADLINE.toNanos()) {
        return Future.failedFuture(new StatusException(GrpcStatus.DEADLINE_EXCEEDED, "The search for the records on which"
            + " account '" + account + "' has the permission '" + permission + "' took longer than " + LIST_DEADLINE
                .toSeconds()
            + " s."));
      }
      return Future.succeededFuture(names.stream().map(name -> ResourceName.create(name.substring(RECORD.length() + 1)))
          .toList());
    });
  }

  private TupleKey toTuple(ResourceName resource, String relation, String user) {
    return TupleKey.newBuilder().setObject(RECORD + ":" + resource).setRelation(relation).setUser(user).build();
  }

  private Struct toContext(String permission) {
    return Struct.newBuilder().putFields(PERMISSION, Value.newBuilder().setStringValue(permission).build()).build();
  }
}
