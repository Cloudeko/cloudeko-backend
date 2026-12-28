package dev.cloudeko.backend.client;

import io.vertx.core.AsyncResult;
import io.vertx.core.Context;
import io.vertx.core.Handler;
import io.vertx.core.internal.ContextInternal;
import io.vertx.core.internal.concurrent.InboundMessageQueue;
import io.vertx.core.streams.ReadStream;
import java.util.List;

abstract class BackendStream<T, S extends BackendStream<T, S>> implements ReadStream<T> {

  private static final int LOW_WATER_MARK = 64;
  private static final int HIGH_WATER_MARK = 256;

  final ContextInternal context;
  private final Queue queue;
  private Handler<T> handler;
  private Handler<Throwable> exceptionHandler;
  private Handler<Void> endHandler;
  private AsyncResult<Void> end;
  private int waitingCount;
  private boolean isStarted;
  private boolean isFinished;

  BackendStream(Context context) {
    this.context = (ContextInternal) context;
    this.queue = new Queue();
  }

  @Override
  @SuppressWarnings("unchecked")
  public S handler(Handler<T> handler) {
    context.execute(() -> {
      this.handler = handler;
      if (handler != null && !isStarted) {
        isStarted = true;
        startSource();
      }
    });
    return (S) this;
  }

  @Override
  @SuppressWarnings("unchecked")
  public S exceptionHandler(Handler<Throwable> handler) {
    context.execute(() -> {
      exceptionHandler = handler;
      handleEnd();
    });
    return (S) this;
  }

  @Override
  @SuppressWarnings("unchecked")
  public S endHandler(Handler<Void> handler) {
    context.execute(() -> {
      endHandler = handler;
      handleEnd();
    });
    return (S) this;
  }

  @Override
  @SuppressWarnings("unchecked")
  public S pause() {
    queue.pause();
    return (S) this;
  }

  @Override
  public S resume() {
    return fetch(Long.MAX_VALUE);
  }

  @Override
  @SuppressWarnings("unchecked")
  public S fetch(long amount) {
    queue.fetch(amount);
    return (S) this;
  }

  abstract void startSource();

  abstract void pauseSource();

  abstract void resumeSource();

  void write(List<T> elements) {
    waitingCount += elements.size();
    queue.write(elements);
  }

  void clear() {
    queue.close();
  }

  void end(AsyncResult<Void> end) {
    context.execute(() -> {
      this.end = end;
      handleEnd();
    });
  }

  private void handleEnd() {
    if (isFinished || end == null || waitingCount > 0) {
      return;
    }
    if (end.failed() && exceptionHandler != null) {
      isFinished = true;
      context.dispatch(end.cause(), exceptionHandler);
    } else if (end.succeeded() && endHandler != null) {
      isFinished = true;
      context.dispatch(null, endHandler);
    }
  }

  private class Queue extends InboundMessageQueue<T> {

    Queue() {
      super(context.executor(), context.executor(), LOW_WATER_MARK, HIGH_WATER_MARK);
    }

    @Override
    protected void handleMessage(T element) {
      if (handler != null) {
        context.dispatch(element, handler);
      }
      handleDispose(element);
    }

    @Override
    protected void handleDispose(T element) {
      waitingCount--;
      handleEnd();
    }

    @Override
    protected void handlePause() {
      pauseSource();
    }

    @Override
    protected void handleResume() {
      resumeSource();
    }
  }
}
