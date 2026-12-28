package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteResponse;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

/**
 * One write of a batch. {@link #prepare} runs before the transaction and does what the transaction cannot include,
 * such as setting the password of a new account. No binding can change while a write runs for which
 * {@link #isLockRequired} returns {@code true}.
 */
interface RecordWrite {

  static RecordWrite create(StoreCatalog stores, Write write) {
    return switch (write.getOperationCase()) {
      case CREATE -> new CreateWrite(stores.getStore(write.getCreate().getRecord()), write.getCreate());
      case UPDATE -> new UpdateWrite(stores.getStore(write.getUpdate().getRecord()), write.getUpdate());
      case UPSERT -> new UpsertWrite(stores.getStore(write.getUpsert().getRecord()), write.getUpsert());
      case DELETE -> new DeleteWrite(stores.getStore(write.getDelete().getCollection()), write.getDelete());
      case REQUIRE -> new RequireWrite(stores.getStore(write.getRequire().getCollection()), write.getRequire());
      case UPDATE_RECORDS -> new QueryUpdateWrite(stores, write.getUpdateRecords());
      case DELETE_RECORDS -> new QueryDeleteWrite(stores.getStore(write.getDeleteRecords().getQuery().getCollection()),
          write.getDeleteRecords());
      case OPERATION_NOT_SET -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "A write has no operation.");
    };
  }

  default boolean isLockRequired() {
    return false;
  }

  default Future<Void> prepare(WriteBatch batch) {
    return Future.succeededFuture();
  }

  Future<WriteResponse> execute(WriteBatch batch);
}
