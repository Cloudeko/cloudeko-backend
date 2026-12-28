package dev.cloudeko.backend.collection.internal;

import io.vertx.core.AsyncResult;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.eventbus.MessageConsumer;
import io.vertx.core.json.JsonArray;
import io.vertx.core.streams.ReadStream;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * A stream of messages about one collection. It reads the next messages only when its handler can accept them, so a
 * slow handler does not fill the memory. When there are none, it waits until {@link #refresh()} is called. It fails when
 * the definition of the collection changes.
 */
public abstract class CollectionStream<T> implements ReadStream<T> {

  private final Vertx vertx;
  private final Deque<T> messages = new ArrayDeque<>();
  private final Promise<Void> closePromise = Promise.promise();
  private Handler<T> handler;
  private Handler<Throwable> exceptionHandler;
  private Handler<Void> endHandler;
  private long demand = Long.MAX_VALUE;
  private boolean hasChanges = true;
  private boolean isReading;

  protected CollectionStream(Vertx vertx, CollectionCatalog catalog, Collection collection) {
    this.vertx = vertx;
    closePromise.future().onComplete(this::handleClose);
    this.<JsonArray> subscribe(catalog.getAddress(), names -> {
      if (names.contains(collection.getName())) {
        fail(new StatusException(GrpcStatus.UNAVAILABLE, "Collection '" + collection.getName()
            + "' has changed. Start the call again."));
      }
    });
  }

  /**
   * Reads the next messages. The list is empty when there are none, and the stream then waits for {@link #refresh()}.
   */
  protected abstract Future<List<T>> readMessages();

  /**
   * Calls the handler for each message to an event bus address, until the stream ends.
   */
  protected <M> void subscribe(String address, Handler<M> handler) {
    MessageConsumer<M> consumer = vertx.eventBus().localConsumer(address, message -> handler.handle(message.body()));
    closePromise.future().onComplete(_ -> consumer.unregister());
  }

  /**
   * Reads again, because there can be new messages.
   */
  public void refresh() {
    hasChanges = true;
    sendMessages();
  }

  /**
   * Returns a future that completes when the stream is closed, and fails when the stream fails.
   */
  public Future<Void> getCloseFuture() {
    return closePromise.future();
  }

  /**
   * Ends the stream. Its end handler is called.
   */
  public void close() {
    closePromise.tryComplete();
  }

  /**
   * Ends the stream with a failure. Its exception handler is called.
   */
  public void fail(Throwable failure) {
    closePromise.tryFail(failure);
  }

  @Override
  public CollectionStream<T> handler(Handler<T> handler) {
    this.handler = handler;
    sendMessages();
    return this;
  }

  @Override
  public CollectionStream<T> exceptionHandler(Handler<Throwable> handler) {
    exceptionHandler = handler;
    return this;
  }

  @Override
  public CollectionStream<T> endHandler(Handler<Void> handler) {
    endHandler = handler;
    return this;
  }

  @Override
  public CollectionStream<T> pause() {
    demand = 0;
    return this;
  }

  @Override
  public CollectionStream<T> resume() {
    return fetch(Long.MAX_VALUE);
  }

  @Override
  public CollectionStream<T> fetch(long amount) {
    demand = Long.MAX_VALUE - demand > amount ? demand + amount : Long.MAX_VALUE;
    sendMessages();
    return this;
  }

  private void sendMessages() {
    while (canSend() && !messages.isEmpty()) {
      if (demand != Long.MAX_VALUE) {
        demand--;
      }
      handler.handle(messages.poll());
    }
    if (canSend() && hasChanges && !isReading) {
      hasChanges = false;
      isReading = true;
      Future.succeededFuture().compose(_ -> readMessages()).onComplete(this::handleRead);
    }
  }

  private void handleRead(AsyncResult<List<T>> read) {
    isReading = false;
    if (read.failed()) {
      fail(read.cause());
      return;
    }
    messages.addAll(read.result());
    hasChanges |= !read.result().isEmpty();
    sendMessages();
  }

  private boolean canSend() {
    return handler != null && demand > 0 && !closePromise.future().isComplete();
  }

  private void handleClose(AsyncResult<Void> completion) {
    messages.clear();
    if (completion.failed() && exceptionHandler != null) {
      exceptionHandler.handle(completion.cause());
    } else if (completion.succeeded() && endHandler != null) {
      endHandler.handle(null);
    }
  }
}
