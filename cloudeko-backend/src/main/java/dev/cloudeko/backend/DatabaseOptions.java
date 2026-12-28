package dev.cloudeko.backend;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The database of a {@link BackendService}. The scheme of the URL selects the database system:
 *
 * <table>
 * <caption>Database systems and their URLs</caption>
 * <tr>
 * <th>Database system</th>
 * <th>Example of a URL</th>
 * </tr>
 * <tr>
 * <td>PostgreSQL</td>
 * <td>{@code postgresql://db.example.com:5432/backend}</td>
 * </tr>
 * <tr>
 * <td>MariaDB</td>
 * <td>{@code mariadb://db.example.com:3306/backend}</td>
 * </tr>
 * <tr>
 * <td>SQL Server</td>
 * <td>{@code sqlserver://db.example.com:1433/backend}</td>
 * </tr>
 * <tr>
 * <td>SQLite, as a file in the data folder</td>
 * <td>{@code sqlite:backend.db}</td>
 * </tr>
 * </table>
 *
 * <p>
 * SQLite has no users, so {@code user} and {@code password} must not be set for it. Every other database system
 * requires a user.
 */
@DataObject
@JsonGen(publicConverter = false)
public class DatabaseOptions {

  private String url;
  private String user;
  private String password;

  public DatabaseOptions() {
  }

  public DatabaseOptions(DatabaseOptions options) {
    url = options.url;
    user = options.user;
    password = options.password;
  }

  public DatabaseOptions(JsonObject json) {
    this();
    DatabaseOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the URL, or {@code null} when it is not set
   */
  public String getUrl() {
    return url;
  }

  /**
   * Set the URL of the database. It must not contain a user or a password. This option is required.
   *
   * @param url the URL
   * @return a reference to this, so the API can be used fluently
   */
  public DatabaseOptions setUrl(String url) {
    if (url == null || url.isEmpty()) {
      throw new IllegalArgumentException("Field 'database.url' must not be empty.");
    }
    this.url = url;
    return this;
  }

  /**
   * @return the user, or {@code null} when it is not set
   */
  public String getUser() {
    return user;
  }

  /**
   * Set the user that the service connects to the database as.
   *
   * @param user the name of the user
   * @return a reference to this, so the API can be used fluently
   */
  public DatabaseOptions setUser(String user) {
    if (user == null || user.isEmpty()) {
      throw new IllegalArgumentException("Field 'database.user' must not be empty.");
    }
    this.user = user;
    return this;
  }

  /**
   * @return the password, or {@code null} when it is not set
   */
  public String getPassword() {
    return password;
  }

  /**
   * Set the password of the user.
   *
   * @param password the password
   * @return a reference to this, so the API can be used fluently
   */
  public DatabaseOptions setPassword(String password) {
    if (password == null) {
      throw new IllegalArgumentException("Field 'database.password' must not be null.");
    }
    this.password = password;
    return this;
  }

  /**
   * @return the options as JSON, including the password
   */
  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    DatabaseOptionsConverter.toJson(this, json);
    return json;
  }

  @Override
  public String toString() {
    JsonObject json = toJson();
    json.remove("password");
    return json.encode();
  }
}
