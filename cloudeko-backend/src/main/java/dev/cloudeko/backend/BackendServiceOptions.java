package dev.cloudeko.backend;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.HostAndPort;
import java.util.List;

@DataObject
@JsonGen(publicConverter = false)
public class BackendServiceOptions {

  private String dataDirectory;
  private String socket;
  private DatabaseOptions database;
  private String listen;
  private IdentityOptions identity;

  public BackendServiceOptions() {
  }

  public BackendServiceOptions(BackendServiceOptions options) {
    dataDirectory = options.dataDirectory;
    socket = options.socket;
    database = options.database == null ? null : new DatabaseOptions(options.database);
    listen = options.listen;
    identity = options.identity == null ? null : new IdentityOptions(options.identity);
  }

  public BackendServiceOptions(JsonObject json) {
    this();
    BackendServiceOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the path of the data folder, or {@code null} when it is not set
   */
  public String getDataDirectory() {
    return dataDirectory;
  }

  /**
   * Set the data folder. It has the root key, which encrypts the secrets in the database, and the database file when
   * the database is SQLite. The service creates the folder when it does not exist. This option is required.
   *
   * @param dataDirectory the path of the folder
   * @return a reference to this, so the API can be used fluently
   */
  public BackendServiceOptions setDataDirectory(String dataDirectory) {
    if (dataDirectory == null || dataDirectory.isEmpty()) {
      throw new IllegalArgumentException("Field 'dataDirectory' must not be empty.");
    }
    this.dataDirectory = dataDirectory;
    return this;
  }

  /**
   * @return the path of the socket, or {@code null} when it is not set
   */
  public String getSocket() {
    return socket;
  }

  /**
   * Set the path of the Unix domain socket for gRPC. The folder of the socket must exist. This option is required.
   *
   * @param socket the path of the socket
   * @return a reference to this, so the API can be used fluently
   */
  public BackendServiceOptions setSocket(String socket) {
    if (socket == null || socket.isEmpty()) {
      throw new IllegalArgumentException("Field 'socket' must not be empty.");
    }
    this.socket = socket;
    return this;
  }

  /**
   * @return the database, or {@code null} when it is not set
   */
  public DatabaseOptions getDatabase() {
    return database;
  }

  /**
   * Set the database. This option is required.
   *
   * @param database the options of the database
   * @return a reference to this, so the API can be used fluently
   */
  public BackendServiceOptions setDatabase(DatabaseOptions database) {
    if (database == null) {
      throw new IllegalArgumentException("Field 'database' must not be null.");
    }
    this.database = database;
    return this;
  }

  /**
   * @return the HTTP address, or {@code null} when it is not set
   */
  public String getListen() {
    return listen;
  }

  /**
   * Set the address for HTTP, which has the OpenID Connect endpoints. The service does not support TLS, so a reverse
   * proxy must provide it. This option is required.
   *
   * @param listen the host and the port, such as {@code 127.0.0.1:9110}
   * @return a reference to this, so the API can be used fluently
   */
  public BackendServiceOptions setListen(String listen) {
    HostAndPort address = listen == null ? null : HostAndPort.parseAuthority(listen, -1);
    if (address == null || address.port() < 0) {
      throw new IllegalArgumentException("Field 'listen' must be a host and a port, such as '127.0.0.1:9110'.");
    }
    this.listen = listen;
    return this;
  }

  /**
   * @return the options for accounts and sign-in, or {@code null} when they are not set
   */
  public IdentityOptions getIdentity() {
    return identity;
  }

  /**
   * Set how people sign in, and who issues their tokens. This option is required.
   *
   * @param identity the options for accounts and sign-in
   * @return a reference to this, so the API can be used fluently
   */
  public BackendServiceOptions setIdentity(IdentityOptions identity) {
    if (identity == null) {
      throw new IllegalArgumentException("Field 'identity' must not be null.");
    }
    JsonObject fields = identity.toJson();
    for (String field : List.of("issuer", "loginUrl", "relyingParty")) {
      if (!fields.containsKey(field)) {
        throw new IllegalArgumentException("Field 'identity." + field + "' is missing.");
      }
    }
    this.identity = identity;
    return this;
  }

  /**
   * @return the options as JSON, including the passwords and secrets
   */
  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    BackendServiceOptionsConverter.toJson(this, json);
    return json;
  }
}
