package dev.cloudeko.backend.tests.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.crypto.tink.Aead;
import dev.cloudeko.backend.access.impl.RootKeyFile;
import dev.cloudeko.backend.tests.VertxTest;
import io.vertx.core.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RootKeyFileTest extends VertxTest {

  private static final byte[] TEXT = { 1, 2, 3 };
  private static final byte[] CONTEXT = { 4 };

  @TempDir
  Path directory;

  private Aead read(Path file) throws Exception {
    return new RootKeyFile(vertx, file).read().await(TIMEOUT);
  }

  @Test
  void keepsTheKeyAfterARestart() throws Exception {
    Path file = directory.resolve("root-key.json");

    byte[] sealed = read(file).encrypt(TEXT, CONTEXT);

    assertThat(read(file).decrypt(sealed, CONTEXT)).isEqualTo(TEXT);
  }

  @Test
  void makesAnotherKeyForAnotherFile() throws Exception {
    byte[] sealed = read(directory.resolve("first.json")).encrypt(TEXT, CONTEXT);

    Aead other = read(directory.resolve("second.json"));

    assertThat(catchThrowable(() -> other.decrypt(sealed, CONTEXT))).isNotNull();
  }

  @Test
  void refusesAFileThatIsNoKeyAndLeavesIt() throws Exception {
    Path file = Files.writeString(directory.resolve("root-key.json"), "{}");

    Throwable failure = catchThrowable(() -> read(file));

    assertThat(failure).isInstanceOf(FileSystemException.class).hasMessageContaining("'" + file + "'");
    assertThat(file).hasContent("{}");
  }

  @Test
  void namesTheFileWhenItsFolderIsMissing() {
    Path file = directory.resolve("missing").resolve("root-key.json");

    Throwable failure = catchThrowable(() -> read(file));

    assertThat(failure).isInstanceOf(FileSystemException.class).hasMessageContaining("'" + file + "'");
  }
}
