package dev.cloudeko.backend.account.internal;

import com.google.crypto.tink.Aead;
import com.google.protobuf.ByteString;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

public record SecretCipher(Aead rootKey) {

  public ByteString encrypt(String id, byte[] content) {
    try {
      return ByteString.copyFrom(rootKey.encrypt(content, id.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException failure) {
      throw new IllegalStateException("A secret cannot be encrypted with the root key.", failure);
    }
  }

  public byte[] decrypt(String id, ByteString content) {
    try {
      return rootKey.decrypt(content.toByteArray(), id.getBytes(StandardCharsets.UTF_8));
    } catch (GeneralSecurityException failure) {
      throw new IllegalStateException("A secret cannot be decrypted, because it was encrypted with another root key.",
          failure);
    }
  }
}
