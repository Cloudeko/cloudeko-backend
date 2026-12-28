package dev.cloudeko.backend.client;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

@DataObject
@JsonGen(publicConverter = false)
public class BackendClientOptions {

  private String socket;

  public BackendClientOptions() {
  }

  public BackendClientOptions(BackendClientOptions other) {
    socket = other.socket;
  }

  public BackendClientOptions(JsonObject json) {
    this();
    BackendClientOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the path of the socket, or {@code null} when it is not set
   */
  public String getSocket() {
    return socket;
  }

  /**
   * Set the path of the Unix domain socket that the backend listens on. It is required.
   *
   * @param socket the path, such as {@code /var/lib/cloudeko/backend/backend.sock}
   * @return a reference to this, so the API can be used fluently
   * @throws IllegalArgumentException when the path is empty
   */
  public BackendClientOptions setSocket(String socket) {
    if (socket == null || socket.isEmpty()) {
      throw new IllegalArgumentException("Field 'socket' must not be empty.");
    }
    this.socket = socket;
    return this;
  }

  /**
   * @return the options as JSON
   */
  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    BackendClientOptionsConverter.toJson(this, json);
    return json;
  }

  @Override
  public String toString() {
    return toJson().encode();
  }
}
