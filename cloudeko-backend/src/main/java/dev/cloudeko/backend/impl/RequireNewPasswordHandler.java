package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.account.internal.AccountAdministration;
import dev.cloudeko.backend.api.v1.RequireNewPasswordRequest;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class RequireNewPasswordHandler extends AccountHandler<RequireNewPasswordRequest, Empty> {

  RequireNewPasswordHandler(RecordService records, CollectionCatalog catalog, AccountAdministration accounts) {
    super(records, catalog, accounts);
  }

  @Override
  protected Future<Empty> respond(RequireNewPasswordRequest request) {
    return checkManager(request.getAccount()).compose(_ -> getAccountAdministration().requireNewPassword(request.getAccount()))
        .map(Empty.getDefaultInstance());
  }
}
