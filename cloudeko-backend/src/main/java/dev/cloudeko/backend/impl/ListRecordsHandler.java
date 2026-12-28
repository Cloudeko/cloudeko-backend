package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.ListRecordsRequest;
import dev.cloudeko.backend.api.v1.ListRecordsResponse;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Future;

class ListRecordsHandler extends UnaryHandler<ListRecordsRequest, ListRecordsResponse> {

  private final RecordService records;

  ListRecordsHandler(RecordService records) {
    this.records = records;
  }

  @Override
  protected Future<ListRecordsResponse> respond(ListRecordsRequest request) {
    return records.list(getUser(), request);
  }
}
