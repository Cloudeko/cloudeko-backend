package dev.cloudeko.backend.account.internal;

import com.google.protobuf.ByteString;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

public record Secret(String value) {

  private static final int BYTES = 32;

  public static Secret create() {
    byte[] bytes = new byte[BYTES];
    new SecureRandom().nextBytes(bytes);
    return new Secret(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
  }

  public ByteString hash() {
    try {
      return ByteString.copyFrom(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException failure) {
      throw new IllegalStateException("The JDK has no SHA-256.", failure);
    }
  }

  @Override
  public String toString() {
    return "Secret";
  }
}
