package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.DeleteFactorRequest;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class DeleteFactorHandler extends AccountHandler<DeleteFactorRequest, Empty> {

  DeleteFactorHandler(RecordService records, CollectionCatalog catalog, AccountAdministration accounts) {
    super(records, catalog, accounts);
  }

  @Override
  protected Future<Empty> respond(DeleteFactorRequest request) {
    return checkManager(request.getAccount()).compose(_ -> getAccountAdministration().deleteFactor(request.getAccount(), request
        .getFactor())).map(Empty.getDefaultInstance());
  }
}
