package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.RenewClientSecretRequest;
import dev.cloudeko.backend.api.v1.RenewClientSecretResponse;
import dev.cloudeko.backend.api.v1.Rule;
import dev.cloudeko.backend.collection.internal.CollectionCatalog;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class RenewClientSecretHandler extends UnaryHandler<RenewClientSecretRequest, RenewClientSecretResponse> {

  private final RecordService records;
  private final ClientApplicationService clients;

  RenewClientSecretHandler(RecordService records, ClientApplicationService clients) {
    this.records = records;
    this.clients = clients;
  }

  @Override
  protected Future<RenewClientSecretResponse> respond(RenewClientSecretRequest request) {
    return records.getStoredRecord(getUser(), CollectionCatalog.CLIENT_APPLICATION, request.getClient(), Rule.Action.UPDATE)
        .compose(_ -> clients.renewSecret(request.getClient()))
        .map(secret -> RenewClientSecretResponse.newBuilder().setSecret(secret).build());
  }
}
