package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.WatchRecordsRequest;
import dev.cloudeko.backend.api.v1.WatchRecordsResponse;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.record.internal.RecordService;

class WatchRecordsHandler extends StreamHandler<WatchRecordsRequest, WatchRecordsResponse> {

  private final RecordService records;

  WatchRecordsHandler(RecordService records) {
    this.records = records;
  }

  @Override
  protected CollectionStream<WatchRecordsResponse> createStream(WatchRecordsRequest request) {
    return records.watch(getUser(), request.getQuery());
  }
}
