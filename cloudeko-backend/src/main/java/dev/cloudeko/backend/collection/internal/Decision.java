package dev.cloudeko.backend.collection.internal;

import dev.cloudeko.database.filter.And;
import dev.cloudeko.database.filter.Filter;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

public sealed interface Decision {

  Filter EVERY_RECORD = new And(List.of());

  Decision and(Decision other);

  Decision or(Decision other);

  Filter toFilter();

  record EveryRecord() implements Decision {

    @Override
    public Decision and(Decision other) {
      return other;
    }

    @Override
    public Decision or(Decision other) {
      return this;
    }

    @Override
    public Filter toFilter() {
      return EVERY_RECORD;
    }
  }

  record NoRecord(String reason) implements Decision {

    @Override
    public Decision and(Decision other) {
      return this;
    }

    @Override
    public Decision or(Decision other) {
      return other instanceof NoRecord ? this : other;
    }

    @Override
    public Filter toFilter() {
      throw new StatusException(GrpcStatus.PERMISSION_DENIED, reason);
    }
  }

  record MatchingRecords(Filter filter) implements Decision {

    @Override
    public Decision and(Decision other) {
      return switch (other) {
        case EveryRecord _ -> this;
        case NoRecord noRecord -> noRecord;
        case MatchingRecords records -> new MatchingRecords(Filter.and(filter, records.filter));
      };
    }

    @Override
    public Decision or(Decision other) {
      return switch (other) {
        case EveryRecord everyRecord -> everyRecord;
        case NoRecord _ -> this;
        case MatchingRecords records -> new MatchingRecords(Filter.or(filter, records.filter));
      };
    }

    @Override
    public Filter toFilter() {
      return filter;
    }
  }
}
