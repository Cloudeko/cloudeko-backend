package dev.cloudeko.backend.client;

import com.google.protobuf.Message;
import dev.cloudeko.backend.client.impl.JsonType;
import dev.cloudeko.backend.client.impl.MessageType;
import io.vertx.core.json.JsonObject;
import java.util.Optional;

/**
 * The backend as a service itself can use it. {@link BackendConnection#asService()} returns it.
 *
 * <p>
 * A service can do more than an account. It creates and changes {@linkplain #collections() collections}, and it runs
 * {@linkplain #trigger(String, String) triggers}. The rules of the collections do not apply to a service, so the
 * methods that it inherits from {@link Backend} can read and change every record.
 */
public class ServiceBackend extends Backend {

  ServiceBackend(BackendConnection connection) {
    super(connection, Optional.empty());
  }

  /**
   * Returns the collections themselves, to create, change, and delete them. To read and write the records of a
   * collection, use {@link #collection(String)}.
   *
   * @return the collections
   */
  public CollectionCatalog collections() {
    return new CollectionCatalog(this);
  }

  /**
   * Returns a trigger of a collection whose records are JSON objects. The trigger does nothing until it is
   * {@linkplain Trigger#start started}.
   *
   * @param collection the name of the collection, such as {@code alarms}
   * @param name the name of the trigger, as the collection {@linkplain Collection#addTrigger(String) declares} it
   * @return the trigger
   */
  public Trigger<JsonObject> trigger(String collection, String name) {
    return new Trigger<>(this, new JsonType(collection), name);
  }

  /**
   * Returns a trigger of a collection whose records are messages from a proto file. The trigger does nothing until it
   * is {@linkplain Trigger#start started}.
   *
   * @param prototype the default instance of the message, such as {@code Alarm.getDefaultInstance()}
   * @param name the name of the trigger, as the option {@code triggers} of the message declares it
   * @param <M> the type of the message
   * @return the trigger
   */
  public <M extends Message> Trigger<M> trigger(M prototype, String name) {
    return new Trigger<>(this, new MessageType<>(prototype), name);
  }
}
