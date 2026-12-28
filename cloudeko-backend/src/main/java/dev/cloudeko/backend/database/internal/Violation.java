package dev.cloudeko.backend.database.internal;

import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

public record Violation(Kind kind, String detail) {
  public StatusException toStatusException() {
    return new StatusException(kind.status, kind.message.formatted(detail));
  }

  public enum Kind {
    CHECK(GrpcStatus.INVALID_ARGUMENT, "A value violates a check of its collection."),
    REQUIRED(GrpcStatus.INVALID_ARGUMENT, "Field '%s' requires a value."),
    LENGTH(GrpcStatus.INVALID_ARGUMENT, "A value of the record is longer than its message allows."),
    RANGE(GrpcStatus.INVALID_ARGUMENT, "A number of the record is out of the range of its column."),
    TEXT(GrpcStatus.INVALID_ARGUMENT, "A string has a character that the database cannot store."),
    REFERENCE(GrpcStatus.FAILED_PRECONDITION, "The write violates a reference between two records. One of them"
        + " does not exist, or another record still refers to it."),
    RULE(GrpcStatus.FAILED_PRECONDITION, "%s"),
    CONFLICT(GrpcStatus.ABORTED, "The database stopped the write because of another write at the same time. Try"
        + " again.");

    private final GrpcStatus status;
    private final String message;

    Kind(GrpcStatus status, String message) {
      this.status = status;
      this.message = message;
    }
  }
}
