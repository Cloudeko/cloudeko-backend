package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.EndSessionRequest;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class EndSessionHandler extends AccountHandler<EndSessionRequest, Empty> {

  EndSessionHandler(RecordService records, CollectionCatalog catalog, AccountAdministration accounts) {
    super(records, catalog, accounts);
  }

  @Override
  protected Future<Empty> respond(EndSessionRequest request) {
    return checkManager(request.getAccount()).compose(_ -> getAccountAdministration().endSession(request.getAccount(), request
        .getSession())).map(Empty.getDefaultInstance());
  }
}
