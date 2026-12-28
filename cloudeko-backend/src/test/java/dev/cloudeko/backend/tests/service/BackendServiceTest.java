package dev.cloudeko.backend.tests.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.backend.BackendService;
import dev.cloudeko.backend.BackendServiceOptions;
import dev.cloudeko.backend.tests.VertxTest;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.net.SocketException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class BackendServiceTest extends VertxTest {

  @TempDir
  Path directory;

  private JsonObject createSettings() {
    return new JsonObject().put("dataDirectory", directory.toString()).put("socket", directory.resolve("backend.sock")
        .toString()).put("database", new JsonObject().put("url", "sqlite:backend.db")).put("listen", "127.0.0.1:9110")
        .put("identity", new JsonObject().put("issuer", "https://auth.example.com").put("loginUrl",
            "https://console.example.com/login").put("relyingParty",
                new JsonObject().put("id", "example.com").put("name",
                    "Plant").put("origins", new JsonArray().add("https://console.example.com")))
            .put("providers",
                new JsonArray().add(new JsonObject().put("name", "google").put("clientId", "backend").put(
                    "clientSecret", "hunter2").put("authorizationUrl", "https://accounts.example.com/auth").put(
                        "tokenUrl", "https://accounts.example.com/token")
                    .put("userInfoUrl",
                        "https://accounts.example.com/userinfo")
                    .put("scopes", new JsonArray().add("openid")))));
  }

  private void assertRefused(JsonObject settings, String... parts) {
    assertThatIllegalArgumentException().isThrownBy(() -> BackendService.create(new BackendServiceOptions(settings)))
        .satisfies(failure -> assertThat(failure.getMessage()).contains(parts).doesNotContain("hunter2"));
  }

  @Test
  void takesASettingsFile() {
    assertThat(BackendService.create(new BackendServiceOptions(createSettings()))).isNotNull();
  }

  @ParameterizedTest
  @ValueSource(strings = { "dataDirectory", "socket", "database", "listen", "identity" })
  void namesASettingThatIsMissing(String name) {
    JsonObject settings = createSettings();
    settings.remove(name);

    assertRefused(settings, "'" + name + "' is missing");
  }

  @ParameterizedTest
  @ValueSource(strings = { "issuer", "loginUrl", "relyingParty" })
  void namesASettingOfTheIdentityThatIsMissing(String name) {
    JsonObject settings = createSettings();
    settings.getJsonObject("identity").remove(name);

    assertRefused(settings, "'identity." + name + "' is missing");
  }

  @Test
  void needsNoIdentityProvider() {
    JsonObject settings = createSettings();
    settings.getJsonObject("identity").remove("providers");

    assertThat(BackendService.create(new BackendServiceOptions(settings))).isNotNull();
  }

  @ParameterizedTest
  @ValueSource(strings = { "name", "clientId", "clientSecret", "authorizationUrl", "tokenUrl", "userInfoUrl" })
  void namesASettingOfAProviderThatIsMissing(String name) {
    JsonObject settings = createSettings();
    settings.getJsonObject("identity").getJsonArray("providers").getJsonObject(0).remove(name);

    assertRefused(settings, "'identity.providers." + name + "' is missing");
  }

  @ParameterizedTest
  @ValueSource(strings = { "id", "name", "origins" })
  void namesASettingOfTheRelyingPartyThatIsMissing(String name) {
    JsonObject settings = createSettings();
    settings.getJsonObject("identity").getJsonObject("relyingParty").remove(name);

    assertRefused(settings, "'identity.relyingParty." + name + "' is missing");
  }

  @ParameterizedTest
  @CsvSource({ "listen, 9110", "listen, 127.0.0.1", "socket, ''", "dataDirectory, ''" })
  void refusesAWrongValue(String name, String value) {
    assertRefused(createSettings().put(name, value), "'" + name + "'");
  }

  @ParameterizedTest
  @CsvSource({ "issuer, http://auth.example.com", "issuer, https://auth.example.com/", "issuer, auth.example.com",
      "issuer, https://auth.example.com?x=1", "issuer, https://me@auth.example.com", "issuer, ':'",
      "loginUrl, https://console.example.com/#login" })
  void refusesAWrongValueOfTheIdentity(String name, String value) {
    JsonObject settings = createSettings();
    settings.getJsonObject("identity").put(name, value);

    assertRefused(settings, "'identity." + name + "'");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = { "oracle://db/backend", "jdbc:postgresql://db/backend", "backend" })
  void refusesAnUnknownDatabase(String url) {
    assertRefused(createSettings().put("database", new JsonObject().put("url", url).put("password", "hunter2")),
        "'database.url'");
  }

  @ParameterizedTest
  @CsvSource({ "name, Google", "name, google-", "tokenUrl, http://accounts.example.com/token",
      "authorizationUrl, https://accounts.example.com/auth?x=1", "clientSecret, ''" })
  void refusesAWrongValueOfAProvider(String name, String value) {
    JsonObject settings = createSettings();
    settings.getJsonObject("identity").getJsonArray("providers").getJsonObject(0).put(name, value);

    assertRefused(settings, "'identity.providers." + name + "'");
  }

  @ParameterizedTest
  @ValueSource(strings = { "http://localhost:9110", "http://127.0.0.1", "https://auth.example.com:8443/plant",
      "https://[::1]:9110" })
  void takesTheIssuer(String url) {
    JsonObject settings = createSettings();
    settings.getJsonObject("identity").put("issuer", url);

    assertThat(BackendService.create(new BackendServiceOptions(settings))).isNotNull();
  }

  @Test
  void refusesTwoProvidersWithOneName() {
    JsonObject settings = createSettings();
    JsonArray providers = settings.getJsonObject("identity").getJsonArray("providers");
    providers.add(providers.getJsonObject(0).copy());

    assertRefused(settings, "'google'", "twice");
  }

  @Test
  void failsWhenItsSocketCannotBeOpened() {
    BackendServiceOptions options = new BackendServiceOptions(createSettings()).setListen("127.0.0.1:0").setSocket(directory
        .resolve("missing/backend.sock").toString());

    assertThatThrownBy(() -> vertx.deployVerticle(BackendService.create(options)).await(TIMEOUT)).isInstanceOf(
        SocketException.class).hasMessageContaining("missing/backend.sock");
  }

  @Test
  void failsWhenItsDataFolderIsAFile() throws Exception {
    Path file = Files.createFile(directory.resolve("data"));
    BackendServiceOptions options = new BackendServiceOptions(createSettings()).setDataDirectory(file.toString());

    assertThatThrownBy(() -> vertx.deployVerticle(BackendService.create(options)).await(TIMEOUT)).hasMessageContaining(
        file.toString());
  }
}
