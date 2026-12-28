package dev.cloudeko.backend.access.internal;

import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

/**
 * Something on which a role can be granted: a record, or the whole installation. The installation has no collection and
 * no id, as in the API.
 */
public record ResourceName(String collection, String id) {
  public static final ResourceName INSTALLATION = new ResourceName("", "");
  private static final String INSTALLATION_NAME = "installation";
  private static final int MAX_LENGTH = 255;

  public static ResourceName create(String name) {
    int slash = name.indexOf('/');
    return slash < 0 ? INSTALLATION : new ResourceName(name.substring(0, slash), name.substring(slash + 1));
  }

  public boolean isValid() {
    return !collection.isEmpty() && !id.isEmpty() && toString().length() <= MAX_LENGTH && id.codePoints().noneMatch(
        character -> character == ':' || character == '#' || Character.isWhitespace(character) || Character.isISOControl(
            character));
  }

  public ResourceName toValidName() {
    return isValid() ? this : INSTALLATION;
  }

  public void checkValid() {
    if (!isValid()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'id' of '" + collection + "' must not contain"
          + " ':', '#', or white space.");
    }
  }

  @Override
  public String toString() {
    return equals(INSTALLATION) ? INSTALLATION_NAME : collection + "/" + id;
  }
}
