package dev.cloudeko.backend.client;

import dev.cloudeko.backend.client.impl.GrowingDelay;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Promise;
import io.vertx.grpc.client.GrpcClientResponse;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * The responses of a streaming call. When the connection is lost, the stream makes the same call again. The first delay
 * is 100 ms, and it grows up to 10 s.
 *
 * <p>
 * Only {@link #start()} and {@link #close()} can be called from another context than the one of the stream.
 */
class ResponseStream<Request, Response> {

  private static final Duration FIRST_DELAY = Duration.ofMillis(100);
  private static final Duration LONGEST_DELAY = Duration.ofSeconds(10);

  private final BackendClient client;
  private final Context context;
  private final Supplier<Future<GrpcClientResponse<Request, Response>>> call;
  private final GrowingDelay delay = new GrowingDelay(FIRST_DELAY, LONGEST_DELAY);
  private final Promise<Void> end = Promise.promise();
  private Handler<Response> handler;
  private Handler<Void> openHandler;
  private GrpcClientResponse<Request, Response> response;
  private boolean isPaused;

  ResponseStream(BackendClient client, Context context, Supplier<Future<GrpcClientResponse<Request, Response>>> call) {
    this.client = client;
    this.context = context;
    this.call = call;
  }

  ResponseStream<Request, Response> handler(Handler<Response> handler) {
    this.handler = handler;
    return this;
  }

  ResponseStream<Request, Response> openHandler(Handler<Void> handler) {
    openHandler = handler;
    return this;
  }

  Future<Void> start() {
    Promise<Void> start = Promise.promise();
    context.runOnContext(_ -> call.get().onSuccess(this::read).onFailure(end::tryFail).<Void> mapEmpty().onComplete(
        start));
    return start.future();
  }

  Future<Void> end() {
    return end.future();
  }

  Future<Void> close() {
    context.runOnContext(_ -> {
      if (end.tryComplete() && response != null) {
        response.request().cancel();
      }
    });
    return end.future().transform(_ -> Future.succeededFuture());
  }

  void pause() {
    isPaused = true;
    if (response != null) {
      response.pause();
    }
  }

  void resume() {
    isPaused = false;
    if (response != null) {
      response.resume();
    }
  }

  private void read(GrpcClientResponse<Request, Response> next) {
    if (end.future().isComplete()) {
      next.request().cancel();
      return;
    }
    response = next;
    delay.reset();
    if (openHandler != null) {
      openHandler.handle(null);
    }
    next.handler(message -> {
      if (!end.future().isComplete()) {
        handler.handle(message);
      }
    });
    if (isPaused) {
      next.pause();
    }
    next.end().onSuccess(_ -> restart()).onFailure(failure -> {
      Throwable cause = client.toException(next, failure);
      if (isLost(cause) || cause instanceof BackendException exception && exception
          .getStatus() == GrpcStatus.UNAUTHENTICATED) {
        restart();
      } else {
        end.tryFail(cause);
      }
    });
  }

  private void restart() {
    if (end.future().isComplete()) {
      return;
    }
    client.vertx().setTimer(delay.next().toMillis(), _ -> call.get().onSuccess(this::read).onFailure(failure -> {
      if (isLost(failure)) {
        restart();
      } else {
        end.tryFail(failure);
      }
    }));
  }

  private boolean isLost(Throwable failure) {
    return failure instanceof BackendException exception
        ? exception.getStatus() == GrpcStatus.UNAVAILABLE
        : !(failure instanceof IllegalStateException);
  }
}
