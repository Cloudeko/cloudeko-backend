package dev.cloudeko.backend.client;

import com.google.protobuf.util.Durations;
import dev.cloudeko.backend.api.v1.ConnectRequest;
import dev.cloudeko.backend.api.v1.Connection;
import dev.cloudeko.backend.api.v1.DisconnectRequest;
import dev.cloudeko.backend.api.v1.GetSubjectRequest;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.client.GrpcClientResponse;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.common.ServiceMethod;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The connection of one service to the backend. {@link BackendClient#connect(String)} creates it.
 *
 * <p>
 * A service makes some calls for a person and others for itself. The connection has a method for each:
 *
 * <ul>
 * <li>{@link #asSubject(String)} makes calls as the account of the person. The rules of the collections apply, so a
 * call can only read and change what this account is allowed to. Use it to handle a request from a person.
 * <li>{@link #asService()} makes calls as the service itself. No rules apply. Use it for work that no person requested,
 * such as a cleanup, or to create the collections of the service.
 * </ul>
 *
 * <pre>{@code
 * connection.asSubject(accessToken).collection("alarms").record(id).get();
 * connection.asService().collection("alarms").record(id).get();
 * }</pre>
 *
 * <p>
 * The first call fails with {@code NOT_FOUND} when the account is not allowed to read the alarm. The second one always
 * returns it.
 *
 * <p>
 * {@link #authentication()} signs people in, which provides the access token for the first call.
 *
 * <p>
 * A program does not need to reconnect. When the backend was restarted, or when the connection had no calls for too
 * long, the next call opens a new connection first. Watches and triggers also continue on the new connection.
 */
public class BackendConnection {

  private final BackendClient client;
  private final String service;
  private final ConnectOptions options;
  private final Set<ResponseStream<?, ?>> streams = ConcurrentHashMap.newKeySet();
  private Future<String> serviceToken;
  private boolean isClosed;

  BackendConnection(BackendClient client, String service, ConnectOptions options) {
    this.client = client;
    this.service = Objects.requireNonNull(service, "service");
    this.options = new ConnectOptions(options);
  }

  /**
   * Returns the backend as one account can use it. Every call sends the token, and the rules of the collections decide
   * what the account can read and change. This method makes no call itself.
   *
   * <p>
   * A call fails with {@code UNAUTHENTICATED} when the token has expired. An access token also stops working when its
   * session ends. A Transaction Token works until it expires, 5 min after it was issued.
   *
   * @param token an access token or a Transaction Token of the account
   * @return the backend for this account
   * @throws IllegalArgumentException when the token is empty
   */
  public Backend asSubject(String token) {
    if (token == null || token.isEmpty()) {
      throw new IllegalArgumentException("Argument 'token' must not be empty.");
    }
    return new Backend(this, Optional.of(token));
  }

  /**
   * Returns the backend as the service itself can use it. The rules of the collections do not apply to its calls, so
   * they can read and change every record. This method makes no call itself.
   *
   * @return the backend for this service
   */
  public ServiceBackend asService() {
    return new ServiceBackend(this);
  }

  /**
   * Returns the methods that sign people in, verify their tokens, and end their sessions.
   *
   * @return the authentication of this connection
   */
  public Authentication authentication() {
    return new Authentication(this);
  }

  /**
   * Closes this connection and ends its watches and triggers. Calls that are made after this fail with an
   * {@link IllegalStateException}.
   *
   * @return a future that completes when the connection is closed
   */
  public Future<Void> close() {
    Future<String> lastToken;
    synchronized (this) {
      isClosed = true;
      lastToken = serviceToken;
    }
    client.remove(this);
    return Future.join(List.copyOf(streams).stream().map(ResponseStream::close).toList()).transform(_ -> lastToken)
        .compose(token -> client.send(RecordServiceGrpcClient.Disconnect, DisconnectRequest.getDefaultInstance(),
            toHeaders(token)))
        .<Void> mapEmpty().recover(failure -> failure instanceof BackendException && !isUnauthenticated(failure)
            ? Future.failedFuture(failure)
            : Future.succeededFuture());
  }

  Vertx vertx() {
    return client.vertx();
  }

  synchronized Future<String> connect() {
    ConnectRequest.Builder request = ConnectRequest.newBuilder().setService(service);
    if (options.getIdleTimeout() != null) {
      request.setIdleTimeout(Durations.fromMillis(options.getIdleTimeout()));
    }
    serviceToken = client.send(RecordServiceGrpcClient.Connect, request.build(), Map.of()).map(Connection::getToken);
    return serviceToken;
  }

  <Request, Response> Future<Response> send(ServiceMethod<Response, Request> method, Request request,
      Optional<String> subject) {
    return callWithToken(subject, token -> client.send(method, request, toHeaders(token)));
  }

  <Request, Response> ResponseStream<Request, Response> stream(ServiceMethod<Response, Request> method, Request request,
      Optional<String> subject, Context context) {
    ResponseStream<Request, Response> stream = new ResponseStream<>(client, context, () -> open(method, request, subject));
    streams.add(stream);
    stream.end().onComplete(_ -> streams.remove(stream));
    return stream;
  }

  private <Request, Response> Future<GrpcClientResponse<Request, Response>> open(ServiceMethod<Response, Request> method,
      Request request, Optional<String> subject) {
    return callWithToken(subject, token -> client.open(method, request, toHeaders(token)).compose(
        response -> response.status() == null || response.status() == GrpcStatus.OK
            ? Future.succeededFuture(response)
            : Future.failedFuture(new BackendException(response.status(), response.statusMessage()))));
  }

  private <T> Future<T> callWithToken(Optional<String> subject, Function<String, Future<T>> call) {
    Future<String> firstToken;
    synchronized (this) {
      if (isClosed) {
        return Future.failedFuture(new IllegalStateException("The connection of the service '" + service
            + "' is closed."));
      }
      firstToken = subject.isEmpty() && serviceToken.failed() ? reconnect(serviceToken) : serviceToken;
    }
    if (subject.isPresent()) {
      return call.apply(subject.get());
    }
    return onCurrentContext(firstToken).compose(call).recover(failure -> isUnauthenticated(failure)
        ? hasEnded(firstToken).compose(hasEnded -> hasEnded
            ? onCurrentContext(reconnect(firstToken)).compose(call)
            : Future.failedFuture(failure))
        : Future.failedFuture(failure));
  }

  private Future<Boolean> hasEnded(Future<String> lastToken) {
    return onCurrentContext(lastToken).compose(token -> client.send(RecordServiceGrpcClient.GetSubject, GetSubjectRequest
        .getDefaultInstance(), toHeaders(token))).map(false).recover(
            failure -> isUnauthenticated(failure) ? Future.succeededFuture(true) : Future.failedFuture(failure));
  }

  private synchronized Future<String> reconnect(Future<String> lastToken) {
    return serviceToken == lastToken && !isClosed ? connect() : serviceToken;
  }

  private Future<String> onCurrentContext(Future<String> token) {
    Promise<String> promise = Promise.promise();
    Context context = client.vertx().getOrCreateContext();
    token.onComplete(result -> context.runOnContext(_ -> promise.handle(result)));
    return promise.future();
  }

  private boolean isUnauthenticated(Throwable failure) {
    return failure instanceof BackendException exception && exception.getStatus() == GrpcStatus.UNAUTHENTICATED;
  }

  private Map<String, String> toHeaders(String token) {
    return Map.of("authorization", new TokenCredentials(token).toHttpAuthorization());
  }
}
