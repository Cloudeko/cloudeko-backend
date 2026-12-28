package dev.cloudeko.backend.access.impl;

import dev.cloudeko.backend.access.internal.AccountName;
import io.vertx.core.Future;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;

abstract class IamClient {
  static final String SYSTEM = new AccountName("backend-system").toSubject();

  boolean hasStatus(Throwable failure, GrpcStatus status) {
    return failure instanceof InvalidStatusException invalid && invalid.actualStatus() == status;
  }

  Future<Void> ignoreStatus(GrpcStatus status, Future<?> call) {
    return call.<Void> mapEmpty().recover(failure -> hasStatus(failure, status)
        ? Future.succeededFuture()
        : Future.failedFuture(failure));
  }
}
