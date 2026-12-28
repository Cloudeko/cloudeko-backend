package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.EndSessionsRequest;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class EndSessionsHandler extends AccountHandler<EndSessionsRequest, Empty> {

  EndSessionsHandler(RecordService records, CollectionCatalog catalog, AccountAdministration accounts) {
    super(records, catalog, accounts);
  }

  @Override
  protected Future<Empty> respond(EndSessionsRequest request) {
    return checkManager(request.getAccount()).compose(_ -> getAccountAdministration().endSessions(request.getAccount()))
        .map(Empty
            .getDefaultInstance());
  }
}
