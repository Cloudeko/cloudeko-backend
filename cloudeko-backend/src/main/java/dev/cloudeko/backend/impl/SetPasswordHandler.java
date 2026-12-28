package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.SetPasswordRequest;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class SetPasswordHandler extends AccountHandler<SetPasswordRequest, Empty> {

  SetPasswordHandler(RecordService records, CollectionCatalog catalog, AccountAdministration accounts) {
    super(records, catalog, accounts);
  }

  @Override
  protected Future<Empty> respond(SetPasswordRequest request) {
    return checkManager(request.getAccount()).compose(_ -> getAccountAdministration().setPassword(request.getAccount(), request
        .getPassword())).map(Empty.getDefaultInstance());
  }
}
