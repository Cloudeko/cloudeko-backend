package dev.cloudeko.backend.client;

import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.GetSubjectRequest;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Subject;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteRecordsRequest;
import dev.cloudeko.backend.api.v1.WriteRecordsResponse;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.client.impl.JsonType;
import dev.cloudeko.backend.client.impl.MessageType;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.common.ServiceMethod;
import java.util.List;
import java.util.Optional;

/**
 * The records, accounts, and roles in the backend, as one account can use them.
 *
 * <p>
 * {@link BackendConnection#asSubject(String)} returns a {@code Backend} for an account.
 * {@link BackendConnection#asService()} returns a {@link ServiceBackend}, which has the same methods, and others that
 * only a service can use.
 *
 * <p>
 * Most methods return an object that describes a part of the backend, and make no call. A call is made by a method that
 * returns a {@link Future}, such as {@code get}, {@code page}, or {@code save}:
 *
 * <pre>{@code
 * Backend backend = connection.asSubject(accessToken);
 * RecordCollection<JsonObject> alarms = backend.collection("alarms");
 *
 * alarms.query().where("state = 'active'").page(50, "")
 *     .onSuccess(page -> page.records().forEach(alarm -> System.out.println(alarm.getString("signal"))));
 * }</pre>
 *
 * <h2><a id="access">What an account can do</a></h2>
 *
 * <p>
 * Each collection has {@linkplain Rule rules} that say which records an account can read and change. The
 * backend checks them for every call:
 *
 * <ul>
 * <li>A list, a count, and a watch leave out the records that the account cannot read.
 * <li>Reading a single record fails with {@code NOT_FOUND} when the account cannot read it, as it does when the record
 * does not exist.
 * <li>A write that the rules do not allow fails with {@code PERMISSION_DENIED}.
 * </ul>
 *
 * @see ServiceBackend
 * @see RecordCollection
 */
public class Backend {

  private final BackendConnection connection;
  private final Optional<String> subject;

  Backend(BackendConnection connection, Optional<String> subject) {
    this.connection = connection;
    this.subject = subject;
  }

  /**
   * Returns a collection whose records are JSON objects. This method makes no call, so it does not check that the
   * collection exists.
   *
   * @param name the name of the collection, such as {@code alarms}
   * @return the collection
   */
  public RecordCollection<JsonObject> collection(String name) {
    return new RecordCollection<>(this, new JsonType(name));
  }

  /**
   * Returns a collection whose records are messages from a proto file. This method makes no call, so it does not check
   * that the collection exists.
   *
   * @param prototype the default instance of the message, such as {@code Alarm.getDefaultInstance()}
   * @param <M> the type of the message
   * @return the collection
   */
  public <M extends Message> RecordCollection<M> collection(M prototype) {
    return new RecordCollection<>(this, new MessageType<>(prototype));
  }

  /**
   * Returns the accounts as JSON objects. An installation has one collection of accounts, which a service creates with
   * the type {@link Collection.Type#ACCOUNT}. This method makes no call.
   *
   * @param collection the name of that collection, such as {@code users}
   * @return the accounts
   */
  public AccountCollection<JsonObject> accounts(String collection) {
    return new AccountCollection<>(this, new JsonType(collection));
  }

  /**
   * Returns the accounts as messages from a proto file. This method makes no call.
   *
   * @param prototype the default instance of the account message, such as {@code User.getDefaultInstance()}
   * @param <M> the type of the message
   * @return the accounts
   */
  public <M extends Message> AccountCollection<M> accounts(M prototype) {
    return new AccountCollection<>(this, new MessageType<>(prototype));
  }

  /**
   * Returns the roles of the installation. This method makes no call.
   *
   * @return the roles
   */
  public RoleCollection roles() {
    return new RoleCollection(this);
  }

  /**
   * Returns a reference to one role. A role is a named set of permissions, and it takes effect when a
   * {@linkplain Access#binding(String, String) binding} grants it to an account. This method makes no call, so the role
   * does not have to exist yet.
   *
   * @param id the id of the role, such as {@code shift-supervisor}
   * @return the reference
   */
  public RoleReference role(String id) {
    return new RoleReference(this, id);
  }

  /**
   * Returns the client applications. A client application is another application, such as Grafana, where people sign in
   * with their account of this backend. The backend is its OpenID Connect provider.
   *
   * @return the collection of client applications
   */
  public RecordCollection<ClientApplication> clientApplications() {
    return collection(ClientApplication.getDefaultInstance());
  }

  /**
   * Returns a reference to one client application. This method makes no call.
   *
   * @param id the client ID, such as {@code grafana}
   * @return the reference
   */
  public ClientApplicationReference clientApplication(String id) {
    return new ClientApplicationReference(this, id);
  }

  /**
   * Returns the roles and permissions on the whole installation. A role that is granted here applies to every record.
   *
   * @return the access to the installation
   * @see RecordReference#access()
   */
  public Access access() {
    return new Access(this, "", "");
  }

  /**
   * Creates an empty batch. A batch saves several writes together, or none of them.
   *
   * @return the new batch
   */
  public Batch batch() {
    return new Batch(this);
  }

  /**
   * Returns the account that the calls are made as, with its session and transaction.
   *
   * @return a future that completes with the account. Its fields are empty when a service makes the calls
   */
  public Future<Subject> getSubject() {
    return send(RecordServiceGrpcClient.GetSubject, GetSubjectRequest.getDefaultInstance());
  }

  Vertx vertx() {
    return connection.vertx();
  }

  <Request, Response> Future<Response> send(ServiceMethod<Response, Request> method, Request request) {
    return connection.send(method, request, subject);
  }

  <Request, Response> ResponseStream<Request, Response> stream(ServiceMethod<Response, Request> method, Request request,
      Context context) {
    return connection.stream(method, request, subject, context);
  }

  <Request, Response> Future<Boolean> delete(ServiceMethod<Response, Request> method, Request request) {
    return send(method, request).map(true).recover(failure -> failure instanceof BackendException exception && exception
        .getStatus() == GrpcStatus.NOT_FOUND ? Future.succeededFuture(false) : Future.failedFuture(failure));
  }

  Future<WriteResponse> write(Write write) {
    return write(List.of(write)).map(List::getFirst);
  }

  Future<List<WriteResponse>> write(List<Write> writes) {
    return send(RecordServiceGrpcClient.WriteRecords, WriteRecordsRequest.newBuilder().addAllWrites(writes).build())
        .map(WriteRecordsResponse::getResponsesList);
  }
}
