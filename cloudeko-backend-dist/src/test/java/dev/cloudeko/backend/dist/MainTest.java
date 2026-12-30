package dev.cloudeko.backend.dist;

import static org.assertj.core.api.Assertions.assertThat;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MainTest {

  @TempDir
  private Path folder;

  private final ByteArrayOutputStream errors = new ByteArrayOutputStream();

  private final Map<String, String> environment = new HashMap<>();

  private int run(List<String> arguments) {
    errors.reset();
    return new Main(new PrintStream(errors, true,
        StandardCharsets.UTF_8), environment).run(arguments);
  }

  private int run(String... arguments) {
    return run(List.of(arguments));
  }

  @Test
  void showsHowToUseItWhenItsArgumentsAreWrong() {
    assertThat(run()).isEqualTo(2);
    assertThat(errors.toString(StandardCharsets.UTF_8)).contains("missing", "Usage:", "<SETTINGS_FILE>");
  }

  @Nested
  class Settings {

    private Installation installation;

    @BeforeEach
    void chooseFolder() {
      installation = new Installation(folder);
    }

    private int serve(JsonObject settings) throws IOException {
      return run(installation.write(settings));
    }

    @Test
    void namesASettingThatIsMissing() throws IOException {
      JsonObject settings = installation.createSettings();
      settings.getJsonObject("identity").remove("issuer");

      assertThat(serve(settings)).isEqualTo(2);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("'identity.issuer'");
    }

    @Test
    void namesASettingThatNobodyKnows() throws IOException {
      assertThat(serve(installation.createSettings().put("loginURL", "x"))).isEqualTo(2);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("'loginURL'");
    }

    @Test
    void namesASettingOfTheIdentityThatNobodyKnows() throws IOException {
      JsonObject settings = installation.createSettings();
      settings.getJsonObject("identity").put("provider", new JsonArray());

      assertThat(serve(settings)).isEqualTo(2);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("'identity.provider'");
    }

    @Test
    void neverShowsTheTextOfABrokenFile() throws IOException {
      List<String> arguments = installation.write(installation.createSettings());
      Files.writeString(installation.settingsFile(), "{\n\"database\": hunter2hunter2\n}");

      assertThat(run(arguments)).isEqualTo(2);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("settings.json", "line 2").doesNotContain("hunter2");
    }

    @Test
    void saysThatTheFileIsMissing() {
      assertThat(run(List.of("data", "b.sock", folder.resolve("nothing.json").toString()))).isEqualTo(2);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("nothing.json");
    }

    @ParameterizedTest
    @ValueSource(strings = { "database", "identity" })
    void namesASettingThatIsNoObject(String name) throws IOException {
      environment.put("CLOUDEKO_BACKEND_IDENTITY_PROVIDERS_0_NAME", "google");

      assertThat(serve(installation.createSettings().put(name, "hunter2"))).isEqualTo(2);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("settings.json", "'" + name + "'").doesNotContain(
          "hunter2");
    }

    @Test
    void namesAVariableThatNobodyKnows() throws IOException {
      environment.put("CLOUDEKO_BACKEND_DATABASE_PASWORD", "hunter2");

      assertThat(serve(installation.createSettings())).isEqualTo(2);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("'CLOUDEKO_BACKEND_DATABASE_PASWORD'").doesNotContain(
          "hunter2");
    }

    @Test
    void namesASettingThatIsMissingWithoutAFile() {
      assertThat(run("data", "b.sock")).isEqualTo(2);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("'database");
    }

    @Test
    void usesTheVariablesWithoutAFile() throws IOException {
      environment.putAll(installation.createEnvironment());
      environment.put("CLOUDEKO_BACKEND_DATABASE_URL", "postgresql://127.0.0.1:1/backend");
      environment.put("CLOUDEKO_BACKEND_DATABASE_USER", "u");
      environment.put("CLOUDEKO_BACKEND_DATABASE_PASSWORD", "hunter2");

      assertThat(run(installation.getDataDirectory().toString(), installation.getSocket().toString())).isEqualTo(1);
      assertThat(errors.toString(StandardCharsets.UTF_8)).contains("127.0.0.1:1").doesNotContain("hunter2");
    }

    @Test
    void failsWhenTheDatabaseDoesNotAnswer() throws IOException {
      assertThat(serve(installation.createSettings().put("database", new JsonObject().put("url",
          "postgresql://127.0.0.1:1/backend").put("user", "u").put("password", "hunter2")))).isEqualTo(1);
      assertThat(errors.toString(StandardCharsets.UTF_8)).isNotBlank().doesNotContain("hunter2");
    }
  }
}
