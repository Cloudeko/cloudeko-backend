package dev.cloudeko.backend.access.internal;

public record AccountName(String id) {
  public static final String TYPE = "iam.cloudeko.dev/Account";
  private static final String PREFIX = "accounts/";

  public static AccountName create(String name) {
    return new AccountName(name.substring(PREFIX.length()));
  }

  public String toSubject() {
    return TYPE + ":" + this;
  }

  @Override
  public String toString() {
    return PREFIX + id;
  }
}
