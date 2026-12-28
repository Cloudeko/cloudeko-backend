package dev.cloudeko.backend.connection.internal;

import dev.cloudeko.backend.collection.internal.CollectionStream;
import io.vertx.core.Future;
import io.vertx.ext.auth.User;

/**
 * The connection of a service. It ends when its idle timeout has passed since the last call and no stream of it is
 * open, or when {@link #close()} is called. Its streams then fail with {@code UNAUTHENTICATED}.
 */
public interface ServiceConnection extends User {

  /**
   * Returns the token that the service sends with each call.
   */
  String getToken();

  /**
   * Returns the name of the service.
   */
  String getService();

  /**
   * Adds a stream that the service has opened. The idle timeout does not start before the stream has ended.
   */
  void addStream(CollectionStream<?> stream);

  /**
   * Returns a future that completes when the connection ends.
   */
  Future<Void> getCloseFuture();

  /**
   * Ends the connection and its streams. This has no effect when the connection has already ended.
   */
  void close();
}
