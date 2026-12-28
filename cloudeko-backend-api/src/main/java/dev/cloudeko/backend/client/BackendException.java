package dev.cloudeko.backend.client;

import io.vertx.core.VertxException;
import io.vertx.grpc.common.GrpcStatus;

/**
 * Thrown when the backend rejects a call. The {@linkplain #getStatus() status} is the reason, such as
 * {@link GrpcStatus#PERMISSION_DENIED}, and the message describes it in words.
 *
 * <p>
 * This exception always comes from the backend. When the client cannot connect to the backend, a call fails with the
 * connection error from Vert.x instead.
 */
public class BackendException extends VertxException {

  private final GrpcStatus status;

  public BackendException(GrpcStatus status, String message) {
    super(message, true);
    this.status = status;
  }

  /**
   * Returns the gRPC status of the call, such as {@link GrpcStatus#NOT_FOUND}.
   *
   * @return the status, which is never {@code OK}
   */
  public GrpcStatus getStatus() {
    return status;
  }
}
