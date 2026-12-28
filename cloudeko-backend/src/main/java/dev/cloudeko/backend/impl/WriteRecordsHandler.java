package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.WriteRecordsRequest;
import dev.cloudeko.backend.api.v1.WriteRecordsResponse;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class WriteRecordsHandler extends UnaryHandler<WriteRecordsRequest, WriteRecordsResponse> {

  private final RecordService records;

  WriteRecordsHandler(RecordService records) {
    this.records = records;
  }

  @Override
  protected Future<WriteRecordsResponse> respond(WriteRecordsRequest request) {
    return records.write(getUser(), request.getWritesList()).map(responses -> WriteRecordsResponse.newBuilder()
        .addAllResponses(responses).build());
  }
}
