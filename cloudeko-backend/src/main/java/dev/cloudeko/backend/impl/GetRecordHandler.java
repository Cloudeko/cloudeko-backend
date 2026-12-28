package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.GetRecordRequest;
import dev.cloudeko.backend.api.v1.GetRecordResponse;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class GetRecordHandler extends UnaryHandler<GetRecordRequest, GetRecordResponse> {

  private final RecordService records;

  GetRecordHandler(RecordService records) {
    this.records = records;
  }

  @Override
  protected Future<GetRecordResponse> respond(GetRecordRequest request) {
    return records.get(getUser(), request.getCollection(), request.getId()).map(record -> GetRecordResponse.newBuilder()
        .setRecord(record).build());
  }
}
