package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.CheckPermissionsRequest;
import dev.cloudeko.backend.api.v1.CheckPermissionsResponse;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class CheckPermissionsHandler extends UnaryHandler<CheckPermissionsRequest, CheckPermissionsResponse> {

  private final RecordService records;

  CheckPermissionsHandler(RecordService records) {
    this.records = records;
  }

  @Override
  protected Future<CheckPermissionsResponse> respond(CheckPermissionsRequest request) {
    return records.listPermissions(getUser(), request).map(permissions -> CheckPermissionsResponse.newBuilder()
        .addAllPermissions(permissions).build());
  }
}
