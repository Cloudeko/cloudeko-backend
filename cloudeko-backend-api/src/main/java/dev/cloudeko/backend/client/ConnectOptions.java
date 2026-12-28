package dev.cloudeko.backend.client;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

@DataObject
@JsonGen(publicConverter = false)
public class ConnectOptions {

  private Long idleTimeout;

  public ConnectOptions() {
  }

  public ConnectOptions(ConnectOptions other) {
    idleTimeout = other.idleTimeout;
  }

  public ConnectOptions(JsonObject json) {
    this();
    ConnectOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the idle timeout in milliseconds, or {@code null} when it is not set
   */
  public Long getIdleTimeout() {
    return idleTimeout;
  }

  /**
   * Set how long the backend keeps a connection that makes no calls. It must be between 10 s and 24 h. When it is not
   * set, the backend uses 15 min. A {@link BackendConnection} connects again by itself after this time.
   *
   * @param idleTimeout the time in milliseconds
   * @return a reference to this, so the API can be used fluently
   * @throws IllegalArgumentException when the time is not longer than 0 ms
   */
  public ConnectOptions setIdleTimeout(Long idleTimeout) {
    if (idleTimeout == null || idleTimeout <= 0) {
      throw new IllegalArgumentException("Field 'idleTimeout' must be longer than 0 ms, not " + idleTimeout + " ms.");
    }
    this.idleTimeout = idleTimeout;
    return this;
  }

  /**
   * @return the options as JSON
   */
  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    ConnectOptionsConverter.toJson(this, json);
    return json;
  }

  @Override
  public String toString() {
    return toJson().encode();
  }
}
