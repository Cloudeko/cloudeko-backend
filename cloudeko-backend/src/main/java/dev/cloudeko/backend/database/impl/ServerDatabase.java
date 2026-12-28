package dev.cloudeko.backend.database.impl;

import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.backend.database.internal.Violation;
import dev.cloudeko.schema.protobuf.TableOptions;
import io.vertx.core.Vertx;
import io.vertx.sqlclient.DatabaseException;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.PoolOptions;
import io.vertx.sqlclient.SqlConnectOptions;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

abstract class ServerDatabase implements SqlDatabase {
  private static final Pattern COLUMN = Pattern.compile("(?i)(?:column|field) [\"'](\\w+)");

  private final String scheme;
  private final String url;
  private final String user;
  private final String password;
  private final String databaseName;

  ServerDatabase(DatabaseOptions options, String scheme, int defaultPort) {
    this.scheme = scheme;
    this.user = options.getUser();
    this.password = options.getPassword();
    URI uri = toUri(options.getUrl());
    if (user == null || user.isEmpty()) {
      throw new IllegalArgumentException("Field 'database.user' is missing.");
    }
    int port = uri.getPort() == -1 ? defaultPort : uri.getPort();
    String path = uri.getRawPath() == null ? "" : uri.getRawPath();
    String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
    this.url = scheme + "://" + uri.getHost() + ":" + port + path + query;
    this.databaseName = path.isEmpty() ? "" : uri.getPath().substring(1);
    if (databaseName.isEmpty()) {
      throw new IllegalArgumentException("Field 'database.url' must name a database, as in '" + scheme
          + "://db.example.com/backend'.");
    }
  }

  @Override
  public String getScheme() {
    return scheme;
  }

  @Override
  public String getUrl() {
    return url;
  }

  String getDatabaseName() {
    return databaseName;
  }

  @Override
  public Pool createPool(Vertx vertx) {
    SqlConnectOptions connectOptions = createConnectOptions().setUser(user);
    if (password != null) {
      connectOptions.setPassword(password);
    }
    return Pool.pool(vertx, connectOptions, new PoolOptions().setMaxSize(MAX_POOL_SIZE));
  }

  SqlConnectOptions createConnectOptions() {
    return SqlConnectOptions.fromUri(url);
  }

  @Override
  public boolean hasTransactionalTables() {
    return true;
  }

  @Override
  public TableOptions withNamespace(TableOptions table, String namespace) {
    return table.toBuilder().setSchema(namespace).build();
  }

  @Override
  public Optional<Violation> findViolation(Throwable failure) {
    return failure instanceof DatabaseException exception
        ? findViolationKind(exception).map(kind -> new Violation(kind, switch (kind) {
          case REQUIRED -> getColumn(exception);
          case RULE -> getRule(exception);
          default -> "";
        }))
        : Optional.empty();
  }

  abstract Optional<Violation.Kind> findViolationKind(DatabaseException failure);

  abstract String getRule(DatabaseException failure);

  private String getColumn(DatabaseException failure) {
    Matcher column = COLUMN.matcher(failure.getMessage());
    return column.find() ? column.group(1) : "";
  }

  private URI toUri(String text) {
    URI uri;
    try {
      uri = new URI(text);
    } catch (URISyntaxException _) {
      throw new IllegalArgumentException("Field 'database.url' is not a URL.");
    }
    if (uri.getUserInfo() != null || hasCredentials(uri.getQuery())) {
      throw new IllegalArgumentException("Field 'database.url' must not have a user or a password.");
    }
    if (uri.getHost() == null) {
      throw new IllegalArgumentException("Field 'database.url' must have a host.");
    }
    return uri;
  }

  private boolean hasCredentials(String query) {
    Stream<String> names = query == null
        ? Stream.empty()
        : Arrays.stream(query.split("&")).map(parameter -> parameter.split("=", 2)[0].toLowerCase(Locale.ROOT));
    return names.anyMatch(name -> name.equals("user") || name.equals("password"));
  }
}
