package dev.cloudeko.backend.dist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.core.json.pointer.JsonPointer;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SettingsEnvironmentTest {

  private static final String PROVIDERS = "CLOUDEKO_BACKEND_IDENTITY_PROVIDERS_";

  private JsonObject write(Map<String, String> environment, JsonObject settings) {
    new SettingsEnvironment(environment).writeTo(settings);
    return settings;
  }

  private void assertFails(Map<String, String> environment, JsonObject settings, String... parts) {
    assertThatExceptionOfType(UsageException.class).isThrownBy(() -> write(environment, settings)).withMessageContainingAll(
        parts);
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', textBlock = """
      DATABASE_URL                | /database/url
      DATABASE_USER               | /database/user
      DATABASE_PASSWORD           | /database/password
      LISTEN                      | /listen
      IDENTITY_ISSUER             | /identity/issuer
      IDENTITY_LOGIN_URL          | /identity/loginUrl
      IDENTITY_RELYING_PARTY_ID   | /identity/relyingParty/id
      IDENTITY_RELYING_PARTY_NAME | /identity/relyingParty/name
      """)
  void writesAVariableIntoItsSetting(String variable, String pointer) {
    JsonObject settings = write(Map.of("CLOUDEKO_BACKEND_" + variable, "a, \"b\" \\ ${c}"), new JsonObject());

    assertThat(JsonPointer.from(pointer).queryJson(settings)).isEqualTo("a, \"b\" \\ ${c}");
  }

  @Test
  void splitsTheVariableOfAListAtItsCommas() {
    JsonObject settings = write(
        Map.of("CLOUDEKO_BACKEND_IDENTITY_RELYING_PARTY_ORIGINS", "https://a.example.com, https://b.example.com"),
        new JsonObject());

    assertThat(JsonPointer.from("/identity/relyingParty/origins").queryJson(settings)).isEqualTo(new JsonArray().add(
        "https://a.example.com").add("https://b.example.com"));
  }

  @Test
  void replacesTheValueOfTheFileAndKeepsTheOthers() {
    JsonObject settings = write(Map.of("CLOUDEKO_BACKEND_DATABASE_PASSWORD", "new"), new JsonObject().put("listen",
        "127.0.0.1:9110").put("database", new JsonObject().put("user", "backend").put("password", "old")));

    assertThat(settings).isEqualTo(new JsonObject().put("listen", "127.0.0.1:9110").put("database", new JsonObject().put(
        "user", "backend").put("password", "new")));
  }

  @Test
  void ignoresAnEmptyVariable() {
    JsonObject settings = write(Map.of("CLOUDEKO_BACKEND_DATABASE_USER", "", PROVIDERS + "0_CLIENT_SECRET", ""),
        new JsonObject().put("database", new JsonObject().put("user", "backend")));

    assertThat(settings).isEqualTo(new JsonObject().put("database", new JsonObject().put("user", "backend")));
  }

  @Test
  void ignoresVariablesOfOtherPrograms() {
    assertThat(write(Map.of("DATABASE_PASSWORD", "x", "CLOUDEKO_ENVIRONMENT", "dev", "CLOUDEKO_BACKENDS", "x"),
        new JsonObject())).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({ "CLOUDEKO_BACKEND_DATABASE_PASWORD", "CLOUDEKO_BACKEND_DATABASE", "CLOUDEKO_BACKEND_IDENTITY_LOGINURL",
      "CLOUDEKO_BACKEND_", "CLOUDEKO_BACKEND_IDENTITY_PROVIDERS_0_SECRET", "CLOUDEKO_BACKEND_IDENTITY_PROVIDERS_X_NAME" })
  void namesAVariableOfNoSettingWithoutItsValue(String variable) {
    assertThatExceptionOfType(UsageException.class).isThrownBy(() -> write(Map.of(variable, "hunter2"), new JsonObject()))
        .withMessageContaining("'" + variable + "'").withMessageNotContaining("hunter2");
  }

  @Nested
  class Providers {

    @Test
    void addsTheSecretToAProviderOfTheFile() {
      JsonObject settings = new JsonObject().put("identity", new JsonObject().put("providers", new JsonArray().add(
          new JsonObject().put("name", "google")).add(new JsonObject().put("name", "github"))));

      write(Map.of(PROVIDERS + "1_CLIENT_SECRET", "s3cret"), settings);

      assertThat(settings.getJsonObject("identity").getJsonArray("providers")).isEqualTo(new JsonArray().add(new JsonObject()
          .put("name", "google")).add(new JsonObject().put("name", "github").put("clientSecret", "s3cret")));
    }

    @Test
    void createsProvidersThatTheFileDoesNotHave() {
      JsonObject settings = write(Map.of(PROVIDERS + "0_NAME", "google", PROVIDERS + "0_SCOPES", "openid,email", PROVIDERS
          + "1_NAME", "github", PROVIDERS + "1_AUTHORIZATION_URL", "https://example.com/authorize"), new JsonObject());

      assertThat(settings.getJsonObject("identity").getJsonArray("providers")).isEqualTo(new JsonArray().add(new JsonObject()
          .put("name", "google").put("scopes", new JsonArray().add("openid").add("email"))).add(new JsonObject()
              .put("name",
                  "github")
              .put("authorizationUrl", "https://example.com/authorize")));
    }

    @Test
    void createsMoreThanTenProvidersInTheirOrder() {
      Map<String, String> environment = new HashMap<>();
      for (int position = 0; position < 12; position++) {
        environment.put(PROVIDERS + position + "_NAME", "p" + position);
      }

      JsonArray providers = write(environment, new JsonObject()).getJsonObject("identity").getJsonArray("providers");

      assertThat(providers).hasSize(12);
      assertThat(providers.getJsonObject(11).getString("name")).isEqualTo("p11");
    }

    @Test
    void namesAProviderThatIsMissing() {
      assertFails(Map.of(PROVIDERS + "0_NAME", "google", PROVIDERS + "2_NAME", "github"), new JsonObject(), "provider 2",
          "provider 1");
    }
  }
}
