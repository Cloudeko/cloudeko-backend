package dev.cloudeko.backend.access.internal;

import java.time.Instant;
import java.util.Map;

/**
 * A session of an account, which begins with a sign-in. Cloudeko IAM stores it together with its labels, which are
 * values that only the backend uses.
 */
public record Session(String id, String account, Instant signInTime, Map<String, String> labels) {

  public static final String ADDRESS = "address";
  public static final String USER_AGENT = "user_agent";
  public static final String CLIENT = "client";
  public static final String SCOPE = "scope";
  public static final String COOKIE = "cookie";

  public Session {
    labels = Map.copyOf(labels);
  }

  /**
   * Returns the id of the client application on a device without a browser that uses the session. It is empty for every
   * other session.
   */
  public String getClient() {
    return labels.getOrDefault(CLIENT, "");
  }

  /**
   * Returns the scope that this client application has requested.
   */
  public String getScope() {
    return labels.getOrDefault(SCOPE, "");
  }
}
