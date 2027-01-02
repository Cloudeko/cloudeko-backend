package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.ListSessionsRequest;
import dev.cloudeko.backend.api.v1.ListSessionsResponse;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class ListSessionsHandler extends AccountHandler<ListSessionsRequest, ListSessionsResponse> {

  ListSessionsHandler(RecordService records, CollectionCatalog catalog, AccountAdministration accounts) {
    super(records, catalog, accounts);
  }

  @Override
  protected Future<ListSessionsResponse> respond(ListSessionsRequest request) {
    return checkManager(request.getAccount()).compose(_ -> getAccountAdministration().listSessions(request.getAccount())).map(
        sessions -> ListSessionsResponse.newBuilder().addAllSessions(sessions).build());
  }
}
