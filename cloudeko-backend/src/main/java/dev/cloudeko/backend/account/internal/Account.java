package dev.cloudeko.backend.account.internal;

import dev.cloudeko.backend.collection.internal.StoredRecord;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.regex.Pattern;

public record Account(String id, String username, String email, String displayName, boolean isDisabled) {

  public static final String USERNAME = "username";
  public static final String EMAIL = "email";
  private static final String DISPLAY_NAME = "display_name";
  private static final Pattern ID_FORMAT = Pattern.compile("[a-z]([a-z0-9-]{0,61}[a-z0-9])?");
  private static final Pattern USERNAME_FORMAT = Pattern.compile("[^\\s@]+");
  private static final Pattern EMAIL_FORMAT = Pattern.compile("[^\\s@]+@[^\\s@]+");

  public static Account create(StoredRecord record) {
    boolean hasDisplayName = record.collection().getDescriptor().findFieldByName(DISPLAY_NAME) != null;
    return new Account(record.getId(), record.getText(USERNAME), record.getText(EMAIL), hasDisplayName
        ? record.getText(DISPLAY_NAME)
        : "", (Boolean) record.getValue("disabled"));
  }

  public void checkValid() {
    if (!ID_FORMAT.matcher(id).matches()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'id' of an account must have at most 63"
          + " characters, consist of lower-case letters, digits, and hyphens, and start with a letter.");
    }
    if (username.isEmpty() && email.isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'username' or 'email' of an account is"
          + " required.");
    }
    if (!username.isEmpty() && !USERNAME_FORMAT.matcher(username).matches()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'username' of an account must not contain"
          + " white space or '@'.");
    }
    if (!email.isEmpty() && !EMAIL_FORMAT.matcher(email).matches()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'email' of an account must be an email"
          + " address, such as 'anne@example.com'.");
    }
  }
}
