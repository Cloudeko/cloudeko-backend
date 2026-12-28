package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.CountRecordsRequest;
import dev.cloudeko.backend.api.v1.CountRecordsResponse;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class CountRecordsHandler extends UnaryHandler<CountRecordsRequest, CountRecordsResponse> {

  private final RecordService records;

  CountRecordsHandler(RecordService records) {
    this.records = records;
  }

  @Override
  protected Future<CountRecordsResponse> respond(CountRecordsRequest request) {
    return records.count(getUser(), request.getQuery()).map(count -> CountRecordsResponse.newBuilder().setCount(count)
        .build());
  }
}
