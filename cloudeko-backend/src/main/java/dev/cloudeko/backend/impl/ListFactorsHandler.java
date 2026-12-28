package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.ListFactorsRequest;
import dev.cloudeko.backend.api.v1.ListFactorsResponse;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class ListFactorsHandler extends AccountHandler<ListFactorsRequest, ListFactorsResponse> {

  ListFactorsHandler(RecordService records, CollectionCatalog catalog, AccountAdministration accounts) {
    super(records, catalog, accounts);
  }

  @Override
  protected Future<ListFactorsResponse> respond(ListFactorsRequest request) {
    return checkManager(request.getAccount()).compose(_ -> getAccountAdministration().listFactors(request.getAccount())).map(
        factors -> ListFactorsResponse.newBuilder().addAllFactors(factors).build());
  }
}
