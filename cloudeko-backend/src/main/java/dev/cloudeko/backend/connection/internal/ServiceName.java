package dev.cloudeko.backend.connection.internal;

import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.User;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.Set;
import java.util.regex.Pattern;

public record ServiceName(String value) {

  public static final String CLAIM = "service";
  private static final int MAX_LENGTH = 40;
  private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");
  private static final Set<String> TAKEN_NAMES = Set.of("public", "dbo", "sys", "guest", "information-schema");
  private static final Pattern TAKEN_PREFIX = Pattern.compile("(pg|db)-.*");

  public ServiceName {
    if (value.length() > MAX_LENGTH || !NAME.matcher(value).matches()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'service' must have at most " + MAX_LENGTH
          + " characters, consist of lower-case letters, digits, and single hyphens, and start with a letter,"
          + " not '" + value + "'.");
    }
    if (TAKEN_NAMES.contains(value) || TAKEN_PREFIX.matcher(value).matches()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'service' must not be '" + value
          + "', because databases have a schema with this name.");
    }
  }

  public User toUser() {
    return User.create(new JsonObject().put(CLAIM, value));
  }
}
