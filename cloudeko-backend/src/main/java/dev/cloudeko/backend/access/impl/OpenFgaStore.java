package dev.cloudeko.backend.access.impl;

import com.google.protobuf.Int32Value;
import com.google.protobuf.Struct;
import dev.cloudeko.openfga.openfga.v1.AuthorizationModel;
import dev.cloudeko.openfga.openfga.v1.CheckRequest;
import dev.cloudeko.openfga.openfga.v1.CheckRequestTupleKey;
import dev.cloudeko.openfga.openfga.v1.CheckResponse;
import dev.cloudeko.openfga.openfga.v1.ContextualTupleKeys;
import dev.cloudeko.openfga.openfga.v1.CreateStoreRequest;
import dev.cloudeko.openfga.openfga.v1.CreateStoreResponse;
import dev.cloudeko.openfga.openfga.v1.ListObjectsRequest;
import dev.cloudeko.openfga.openfga.v1.ListObjectsResponse;
import dev.cloudeko.openfga.openfga.v1.ListStoresRequest;
import dev.cloudeko.openfga.openfga.v1.OpenFGAServiceGrpcClient;
import dev.cloudeko.openfga.openfga.v1.ReadAuthorizationModelsRequest;
import dev.cloudeko.openfga.openfga.v1.ReadRequest;
import dev.cloudeko.openfga.openfga.v1.ReadRequestTupleKey;
import dev.cloudeko.openfga.openfga.v1.Tuple;
import dev.cloudeko.openfga.openfga.v1.TupleKey;
import dev.cloudeko.openfga.openfga.v1.TupleKeyWithoutCondition;
import dev.cloudeko.openfga.openfga.v1.WriteAuthorizationModelRequest;
import dev.cloudeko.openfga.openfga.v1.WriteAuthorizationModelResponse;
import dev.cloudeko.openfga.openfga.v1.WriteRequest;
import dev.cloudeko.openfga.openfga.v1.WriteRequestDeletes;
import dev.cloudeko.openfga.openfga.v1.WriteRequestWrites;
import io.vertx.core.Future;
import io.vertx.core.eventbus.EventBus;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The tuples of the backend in OpenFGA.
 *
 * <p>
 * {@link #listTuples} returns the tuples with the object, relation, and user of the key. An empty relation or user
 * matches every one, and an object such as {@code role:} matches every object of the type. The empty key matches every
 * tuple.
 *
 * <p>
 * {@link #write} deletes and writes tuples in one transaction. A tuple that is already deleted or written has no
 * effect.
 */
class OpenFgaStore {
  private static final String NAME = "cloudeko-backend";
  private static final Int32Value PAGE_SIZE = Int32Value.of(100);
  private static final String IGNORE = "ignore";
  private final String address = "cloudeko-backend.access." + UUID.randomUUID();
  private final OpenFGAServiceGrpcClient client;
  private final EventBus eventBus;
  private String store;
  private String model;

  OpenFgaStore(OpenFGAServiceGrpcClient client, EventBus eventBus) {
    this.client = client;
    this.eventBus = eventBus;
  }

  String getAddress() {
    return address;
  }

  Future<Void> start() {
    return client.listStores(ListStoresRequest.newBuilder().setName(NAME).build())
        .compose(response -> response.getStoresCount() > 0
            ? Future.succeededFuture(response.getStores(0).getId())
            : client.createStore(CreateStoreRequest.newBuilder().setName(NAME).build()).map(CreateStoreResponse::getId))
        .onSuccess(id -> store = id)
        .compose(_ -> client.readAuthorizationModels(ReadAuthorizationModelsRequest.newBuilder().setStoreId(store)
            .setPageSize(Int32Value.of(1)).build()))
        .compose(response -> writeModel(response.getAuthorizationModelsList()))
        .onSuccess(id -> model = id)
        .mapEmpty();
  }

  Future<Boolean> isAllowed(TupleKey tuple, List<TupleKey> contextualTuples, Struct context) {
    CheckRequest.Builder request = CheckRequest.newBuilder()
        .setStoreId(store)
        .setAuthorizationModelId(model)
        .setTupleKey(CheckRequestTupleKey.newBuilder().setObject(tuple.getObject()).setRelation(tuple.getRelation())
            .setUser(tuple.getUser()))
        .setContext(context);
    if (!contextualTuples.isEmpty()) {
      request.setContextualTuples(ContextualTupleKeys.newBuilder().addAllTupleKeys(contextualTuples));
    }
    return client.check(request.build()).map(CheckResponse::getAllowed);
  }

  Future<List<String>> listObjects(String type, String relation, String user, Struct context) {
    return client.listObjects(ListObjectsRequest.newBuilder()
        .setStoreId(store)
        .setAuthorizationModelId(model)
        .setType(type)
        .setRelation(relation)
        .setUser(user)
        .setContext(context)
        .build()).map(ListObjectsResponse::getObjectsList);
  }

  Future<List<Tuple>> listTuples(ReadRequestTupleKey key) {
    ReadRequest.Builder request = ReadRequest.newBuilder().setStoreId(store).setPageSize(PAGE_SIZE);
    if (!key.equals(ReadRequestTupleKey.getDefaultInstance())) {
      request.setTupleKey(key);
    }
    return listTuples(request, new ArrayList<>());
  }

  Future<Void> writeTuples(List<TupleKey> deletes, List<TupleKey> writes) {
    WriteRequest.Builder request = WriteRequest.newBuilder().setStoreId(store).setAuthorizationModelId(model);
    if (!deletes.isEmpty()) {
      request.setDeletes(WriteRequestDeletes.newBuilder().setOnMissing(IGNORE).addAllTupleKeys(deletes.stream().map(
          tuple -> TupleKeyWithoutCondition.newBuilder().setObject(tuple.getObject()).setRelation(tuple.getRelation())
              .setUser(tuple.getUser()).build())
          .toList()));
    }
    if (!writes.isEmpty()) {
      request.setWrites(WriteRequestWrites.newBuilder().setOnDuplicate(IGNORE).addAllTupleKeys(writes));
    }
    return client.write(request.build()).<Void> mapEmpty().onSuccess(_ -> eventBus.publish(address, null));
  }

  private Future<List<Tuple>> listTuples(ReadRequest.Builder request, List<Tuple> tuples) {
    return client.read(request.build()).compose(page -> {
      tuples.addAll(page.getTuplesList());
      return page.getContinuationToken().isEmpty()
          ? Future.succeededFuture(tuples)
          : listTuples(request.setContinuationToken(page.getContinuationToken()), tuples);
    });
  }

  private Future<String> writeModel(List<AuthorizationModel> models) {
    AuthorizationModel next = new AccessModel().toMessage();
    if (!models.isEmpty() && models.getFirst().toBuilder().clearId().build().equals(next)) {
      return Future.succeededFuture(models.getFirst().getId());
    }
    return client.writeAuthorizationModel(WriteAuthorizationModelRequest.newBuilder()
        .setStoreId(store)
        .setSchemaVersion(next.getSchemaVersion())
        .addAllTypeDefinitions(next.getTypeDefinitionsList())
        .putAllConditions(next.getConditionsMap())
        .build()).map(WriteAuthorizationModelResponse::getAuthorizationModelId);
  }
}
