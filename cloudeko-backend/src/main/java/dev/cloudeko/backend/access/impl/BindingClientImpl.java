package dev.cloudeko.backend.access.impl;

import static dev.cloudeko.backend.access.impl.AccessModel.ACCOUNT;
import static dev.cloudeko.backend.access.impl.AccessModel.BINDING;
import static dev.cloudeko.backend.access.impl.AccessModel.MEMBER;
import static dev.cloudeko.backend.access.impl.AccessModel.RECORD;
import static dev.cloudeko.backend.access.impl.AccessModel.ROLE;

import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.openfga.openfga.v1.ReadRequestTupleKey;
import dev.cloudeko.openfga.openfga.v1.Tuple;
import dev.cloudeko.openfga.openfga.v1.TupleKey;
import io.vertx.core.Future;
import java.util.List;
import java.util.Optional;

/**
 * The bindings in OpenFGA. The two tuples that connect a role to an account are shared by all records on which the
 * account has this role.
 */
class BindingClientImpl implements BindingClient {
  private static final String RECORD_PREFIX = RECORD + ":";
  private static final String BINDING_PREFIX = BINDING + ":";
  private static final int DELETION_SIZE = 100;
  private final OpenFgaStore store;

  BindingClientImpl(OpenFgaStore store) {
    this.store = store;
  }

  @Override
  public Future<Void> create(Binding binding) {
    return store.writeTuples(List.of(), List.of(toRoleTuple(binding), toMemberTuple(binding), toRecordTuple(binding)));
  }

  @Override
  public Future<Optional<Binding>> find(ResourceName resource, String role, String account) {
    return listByResource(resource).map(bindings -> bindings.stream().filter(binding -> binding.getRole().equals(role)
        && binding.getAccount().equals(account)).findFirst());
  }

  @Override
  public Future<Void> delete(List<Binding> bindings) {
    if (bindings.isEmpty()) {
      return Future.succeededFuture();
    }
    List<Binding> next = bindings.subList(0, Math.min(DELETION_SIZE, bindings.size()));
    return store.writeTuples(next.stream().map(this::toRecordTuple).toList(), List.of())
        .compose(_ -> Future.join(next.stream().map(this::toRoleTuple).distinct().map(this::deleteUnusedBinding).toList()))
        .compose(_ -> delete(bindings.subList(next.size(), bindings.size())));
  }

  @Override
  public Future<List<Binding>> listByResource(ResourceName resource) {
    return resource.isValid() || resource.equals(ResourceName.INSTALLATION)
        ? list(ReadRequestTupleKey.newBuilder().setObject(RECORD_PREFIX + resource).setRelation(BINDING).build())
        : Future.succeededFuture(List.of());
  }

  @Override
  public Future<List<Binding>> listByCollection(String collection) {
    return store.listTuples(ReadRequestTupleKey.getDefaultInstance())
        .map(tuples -> tuples.stream().filter(tuple -> tuple.getKey()
            .getObject().startsWith(RECORD_PREFIX + collection + "/")).map(this::toBinding).toList());
  }

  @Override
  public Future<List<Binding>> listByRole(String role) {
    return listByUser(ROLE, ROLE, role);
  }

  @Override
  public Future<List<Binding>> listByAccount(String account) {
    return listByUser(MEMBER, ACCOUNT, account);
  }

  private Future<List<Binding>> listByUser(String relation, String type, String id) {
    if (!new ResourceName(type, id).isValid()) {
      return Future.succeededFuture(List.of());
    }
    return listTuples(BINDING_PREFIX, relation, type + ":" + id).compose(tuples -> Future.join(tuples
        .stream().map(tuple -> list(
            ReadRequestTupleKey.newBuilder().setObject(RECORD_PREFIX).setRelation(BINDING).setUser(tuple.getKey()
                .getObject()).build()))
        .toList())).map(bindings -> bindings.<List<Binding>> list().stream().flatMap(List::stream).toList());
  }

  private Future<List<Binding>> list(ReadRequestTupleKey key) {
    return store.listTuples(key).map(tuples -> tuples.stream().map(this::toBinding).toList());
  }

  private Future<List<Tuple>> listTuples(String object, String relation, String user) {
    return store.listTuples(ReadRequestTupleKey.newBuilder().setObject(object).setRelation(relation).setUser(user).build());
  }

  private Future<Void> deleteUnusedBinding(TupleKey role) {
    return listTuples(RECORD_PREFIX, BINDING, role.getObject()).compose(tuples -> tuples.isEmpty()
        ? listTuples(role.getObject(), "", "").compose(bindingTuples -> bindingTuples.isEmpty()
            ? Future.succeededFuture()
            : store.writeTuples(bindingTuples.stream().map(Tuple::getKey).toList(), List.of()))
        : Future.succeededFuture());
  }

  private TupleKey toRoleTuple(Binding binding) {
    return TupleKey.newBuilder().setObject(BINDING_PREFIX + toBindingId(binding)).setRelation(ROLE).setUser(ROLE + ":" + binding
        .getRole()).build();
  }

  private TupleKey toMemberTuple(Binding binding) {
    return TupleKey.newBuilder().setObject(BINDING_PREFIX + toBindingId(binding)).setRelation(MEMBER).setUser(ACCOUNT + ":"
        + binding.getAccount()).build();
  }

  private TupleKey toRecordTuple(Binding binding) {
    return TupleKey.newBuilder().setObject(RECORD_PREFIX + new ResourceName(binding.getResourceType(), binding
        .getResourceId())).setRelation(BINDING).setUser(BINDING_PREFIX + toBindingId(binding)).build();
  }

  private String toBindingId(Binding binding) {
    return binding.getRole() + "/" + binding.getAccount();
  }

  private Binding toBinding(Tuple tuple) {
    String name = tuple.getKey().getUser().substring(BINDING_PREFIX.length());
    ResourceName resource = ResourceName.create(tuple.getKey().getObject().substring(RECORD_PREFIX.length()));
    return Binding.newBuilder()
        .setRole(name.substring(0, name.lastIndexOf('/')))
        .setAccount(name.substring(name.lastIndexOf('/') + 1))
        .setResourceType(resource.collection())
        .setResourceId(resource.id())
        .setCreateTime(tuple.getTimestamp())
        .build();
  }
}
