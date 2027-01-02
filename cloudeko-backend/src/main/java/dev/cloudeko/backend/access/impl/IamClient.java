package dev.cloudeko.backend.access.impl;

import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.api.v1.Device;
import io.vertx.core.Future;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import java.util.Map;

abstract class IamClient {
  static final String SYSTEM = new AccountName("backend-system").toSubject();

  private static final int MAX_LABEL_LENGTH = 500;

  boolean hasStatus(Throwable failure, GrpcStatus status) {
    return failure instanceof InvalidStatusException invalid && invalid.actualStatus() == status;
  }

  Future<Void> ignoreStatus(GrpcStatus status, Future<?> call) {
    return call.<Void> mapEmpty().recover(failure -> hasStatus(failure, status)
        ? Future.succeededFuture()
        : Future.failedFuture(failure));
  }

  /**
   * Returns the labels that describe a device. They are empty when the device is, so that a session keeps the labels that
   * it has.
   */
  Map<String, String> toLabels(Device device) {
    return device.equals(Device.getDefaultInstance())
        ? Map.of()
        : Map.of(Session.ADDRESS, toLabel(device.getAddress()), Session.USER_AGENT, toLabel(device.getUserAgent()));
  }

  private String toLabel(String text) {
    int[] characters = text.codePoints().filter(character -> !Character.isISOControl(character)).limit(MAX_LABEL_LENGTH)
        .toArray();
    return new String(characters, 0, characters.length);
  }
}
