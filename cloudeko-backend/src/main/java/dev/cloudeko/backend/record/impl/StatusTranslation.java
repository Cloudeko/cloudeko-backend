package dev.cloudeko.backend.record.impl;

import dev.cloudeko.aip.aip132.InvalidOrderByException;
import dev.cloudeko.aip.aip158.InvalidPageTokenException;
import dev.cloudeko.aip.aip160.InvalidFilterException;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.database.internal.Violation;
import dev.cloudeko.data.DuplicateKeyException;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.function.Supplier;

record StatusTranslation(SqlDatabase database) {

  <T> Future<T> translateFailures(Supplier<Future<T>> work) {
    return Future.succeededFuture().compose(_ -> work.get())
        .recover(failure -> Future.failedFuture(toStatusException(failure)));
  }

  private Throwable toStatusException(Throwable failure) {
    return switch (failure) {
      case StatusException status -> status;
      case DuplicateKeyException _ -> new StatusException(GrpcStatus.ALREADY_EXISTS, "Another record has the"
          + " same id or the same unique fields.");
      case InvalidFilterException exception -> new StatusException(GrpcStatus.INVALID_ARGUMENT, exception.getMessage());
      case InvalidOrderByException exception -> new StatusException(GrpcStatus.INVALID_ARGUMENT, exception.getMessage());
      case InvalidPageTokenException exception -> new StatusException(GrpcStatus.INVALID_ARGUMENT, exception.getMessage());
      default -> database.findViolation(failure).<Throwable> map(Violation::toStatusException).orElse(failure);
    };
  }

  boolean isConflict(Throwable failure) {
    return database.findViolation(failure).filter(violation -> violation.kind() == Violation.Kind.CONFLICT).isPresent();
  }
}
