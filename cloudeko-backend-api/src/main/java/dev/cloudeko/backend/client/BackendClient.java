package dev.cloudeko.backend.client;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.grpc.client.GrpcClientOptions;
import io.vertx.grpc.client.GrpcClientResponse;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.ServiceMethod;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A client for the backend service.
 *
 * <p>
 * A {@code BackendClient} connects to the backend over a Unix domain socket, so both must run on the same machine. A
 * program usually creates one client and uses it until it stops. It {@linkplain #connect(String) connects} under the
 * name of its service, and makes every call through the returned {@link BackendConnection}:
 *
 * <pre>{@code
 * BackendClient client = BackendClient.create(vertx, new BackendClientOptions()
 *     .setSocket("/var/lib/cloudeko/backend/backend.sock"));
 *
 * client.connect("alarm")
 *     .compose(connection -> connection.asService().collection("alarms").query().where("state = 'active'").count())
 *     .onSuccess(count -> System.out.println(count + " alarms are active."));
 * }</pre>
 *
 * <h2>Failures</h2>
 *
 * <p>
 * When the backend rejects a call, the returned future fails with a {@link BackendException}, which has the gRPC
 * status. When the client cannot connect to the backend, for example because it is not running, the future fails with
 * the connection error from Vert.x.
 *
 * <h2>Threads</h2>
 *
 * <p>
 * The methods of a client, and of its connections, can be called from any thread and any Vert.x context.
 *
 * @see BackendConnection
 */
public class BackendClient {

  private static final long MAX_RESPONSE_BYTES = Integer.MAX_VALUE;

  private final Vertx vertx;
  private final GrpcClient client;
  private final SocketAddress address;
  private final Set<BackendConnection> connections = ConcurrentHashMap.newKeySet();

  BackendClient(Vertx vertx, BackendClientOptions options) {
    if (options.getSocket() == null) {
      throw new IllegalArgumentException("Field 'socket' is missing.");
    }
    this.vertx = Objects.requireNonNull(vertx, "vertx");
    this.client = GrpcClient.client(vertx, new GrpcClientOptions().setMaxMessageSize(MAX_RESPONSE_BYTES));
    this.address = SocketAddress.domainSocketAddress(options.getSocket());
  }

  /**
   * Creates a client. This method does not connect to the backend yet.
   *
   * @param vertx the Vert.x instance that the client runs on
   * @param options the options, which must include the path of the socket
   * @return the new client
   * @throws IllegalArgumentException when the options have no socket
   */
  public static BackendClient create(Vertx vertx, BackendClientOptions options) {
    return new BackendClient(vertx, options);
  }

  /**
   * Connects to the backend as a service, with the default options.
   *
   * @param service the name of the service, such as {@code alarm}
   * @return a future that completes with the connection
   * @see #connect(String, ConnectOptions)
   */
  public Future<BackendConnection> connect(String service) {
    return connect(service, new ConnectOptions());
  }

  /**
   * Connects to the backend as a service.
   *
   * <p>
   * The collections that a service creates belong to its name, so a service must always connect with the same one. The
   * name has at most 40 characters. It consists of lower-case letters, digits, and single hyphens, and starts with a
   * letter.
   *
   * @param service the name of the service, such as {@code alarm}
   * @param options the options of the connection
   * @return a future that completes with the connection, or fails with {@code INVALID_ARGUMENT} when the name or an
   * option is not valid
   */
  public Future<BackendConnection> connect(String service, ConnectOptions options) {
    BackendConnection connection = new BackendConnection(this, service, options);
    return connection.connect().onSuccess(_ -> connections.add(connection)).map(connection);
  }

  /**
   * Closes this client and all of its connections. This also ends their watches and triggers.
   *
   * @return a future that completes when the client is closed
   */
  public Future<Void> close() {
    return Future.join(List.copyOf(connections).stream().map(BackendConnection::close).toList()).transform(_ -> client
        .close());
  }

  Vertx vertx() {
    return vertx;
  }

  void remove(BackendConnection connection) {
    connections.remove(connection);
  }

  <Request, Response> Future<Response> send(ServiceMethod<Response, Request> method, Request request,
      Map<String, String> headers) {
    return open(method, request, headers).compose(response -> response.last().recover(failure -> Future.failedFuture(
        toException(response, failure))));
  }

  <Request, Response> Future<GrpcClientResponse<Request, Response>> open(ServiceMethod<Response, Request> method,
      Request request, Map<String, String> headers) {
    return client.request(address, method).compose(call -> {
      call.headers().addAll(headers);
      return call.send(request);
    });
  }

  Throwable toException(GrpcClientResponse<?, ?> response, Throwable failure) {
    return failure instanceof InvalidStatusException
        ? new BackendException(response.status(), response.statusMessage())
        : failure;
  }
}
