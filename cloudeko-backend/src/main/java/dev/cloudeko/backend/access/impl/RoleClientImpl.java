package dev.cloudeko.backend.access.impl;

import static dev.cloudeko.backend.access.impl.AccessModel.ACCOUNT;
import static dev.cloudeko.backend.access.impl.AccessModel.CONDITION;
import static dev.cloudeko.backend.access.impl.AccessModel.FIRST;
import static dev.cloudeko.backend.access.impl.AccessModel.PERMISSIONS;
import static dev.cloudeko.backend.access.impl.AccessModel.ROLE;
import static dev.cloudeko.backend.access.impl.AccessModel.SECOND;

import com.google.protobuf.ListValue;
import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import dev.cloudeko.backend.access.internal.RoleClient;
import dev.cloudeko.backend.api.v1.Role;
import dev.cloudeko.openfga.openfga.v1.ReadRequestTupleKey;
import dev.cloudeko.openfga.openfga.v1.RelationshipCondition;
import dev.cloudeko.openfga.openfga.v1.Tuple;
import dev.cloudeko.openfga.openfga.v1.TupleKey;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

class RoleClientImpl implements RoleClient {
  private static final String PREFIX = ROLE + ":";
  private static final String EVERY_ACCOUNT = ACCOUNT + ":*";
  private static final Pattern ID_FORMAT = Pattern.compile("[A-Za-z0-9._-]{1,63}");
  private final OpenFgaStore store;

  RoleClientImpl(OpenFgaStore store) {
    this.store = store;
  }

  @Override
  public Future<Void> set(Role role) {
    if (!ID_FORMAT.matcher(role.getId()).matches()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'id' of a role must have 1 to 63 characters, and"
          + " consist of letters, digits, hyphens, dots, and underscores.");
    }
    return listTuples(role.getId()).compose(tuples -> {
      if (tuples.size() == 1 && toRole(tuples.getFirst()).equals(role)) {
        return Future.succeededFuture();
      }
      boolean isFirst = tuples.stream().noneMatch(tuple -> tuple.getKey().getRelation().equals(FIRST));
      return store.writeTuples(tuples.stream().map(Tuple::getKey).toList(), List.of(toTuple(role, isFirst ? FIRST : SECOND)));
    });
  }

  @Override
  public Future<Optional<Role>> find(String id) {
    return ID_FORMAT.matcher(id).matches()
        ? listTuples(id).map(tuples -> tuples.stream().map(this::toRole).findFirst())
        : Future.succeededFuture(Optional.empty());
  }

  @Override
  public Future<List<Role>> list() {
    return listTuples("").map(tuples -> tuples.stream().map(this::toRole).sorted(Comparator.comparing(Role::getId)).toList());
  }

  @Override
  public Future<Void> delete(String id) {
    return listTuples(id).compose(tuples -> tuples.isEmpty()
        ? Future.succeededFuture()
        : store.writeTuples(tuples.stream().map(Tuple::getKey).toList(), List.of()));
  }

  private Future<List<Tuple>> listTuples(String id) {
    return store.listTuples(ReadRequestTupleKey.newBuilder().setObject(PREFIX + id).setUser(EVERY_ACCOUNT).build());
  }

  private TupleKey toTuple(Role role, String relation) {
    ListValue permissions = ListValue.newBuilder().addAllValues(role.getPermissionsList().stream().map(
        permission -> Value.newBuilder().setStringValue(permission).build()).toList()).build();
    return TupleKey.newBuilder()
        .setObject(PREFIX + role.getId())
        .setRelation(relation)
        .setUser(EVERY_ACCOUNT)
        .setCondition(RelationshipCondition.newBuilder().setName(CONDITION).setContext(Struct.newBuilder().putFields(
            PERMISSIONS, Value.newBuilder().setListValue(permissions).build())))
        .build();
  }

  private Role toRole(Tuple tuple) {
    ListValue permissions = tuple.getKey().getCondition().getContext().getFieldsOrThrow(PERMISSIONS).getListValue();
    return Role.newBuilder()
        .setId(tuple.getKey().getObject().substring(PREFIX.length()))
        .addAllPermissions(permissions.getValuesList().stream().map(Value::getStringValue).toList())
        .build();
  }
}
