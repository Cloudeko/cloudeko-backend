package dev.cloudeko.backend.record.impl;

import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.database.LockMode;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

class RequireWrite extends QueryWrite {
  RequireWrite(RecordStore store, Query query) {
    super(store, query);
  }

  @Override
  public Future<WriteResponse> execute(WriteBatch batch) {
    return getStore().createWriteAccess(batch).lockRecords(getFilter(), LockMode.SHARE, List.of(Rule.Action.LIST)).compose(
        records -> records.isEmpty()
            ? Future.failedFuture(new StatusException(GrpcStatus.FAILED_PRECONDITION, "No record of '" + getStore().getName()
                + "' matches the required filter '" + getFilter() + "'."))
            : Future.succeededFuture(WriteResponse.getDefaultInstance()));
  }
}
