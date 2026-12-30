package dev.cloudeko.backend.dist;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.core.json.pointer.JsonPointer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The settings that are in environment variables. Every setting of the settings file has a variable. The name of the
 * variable starts with {@code CLOUDEKO_BACKEND_}, followed by the path of the setting in upper case, with underscores
 * between the words. For example, the setting {@code identity.loginUrl} has the variable
 * {@code CLOUDEKO_BACKEND_IDENTITY_LOGIN_URL}.
 *
 * <p>
 * The path of an identity provider contains its position in the list, which starts at 0. For example, the client
 * secret of the first provider has the variable {@code CLOUDEKO_BACKEND_IDENTITY_PROVIDERS_0_CLIENT_SECRET}.
 *
 * <p>
 * A variable with an empty value is ignored, as if it was not set.
 */
class SettingsEnvironment {

  private static final String PREFIX = "CLOUDEKO_BACKEND";
  private static final String PROVIDERS = "/identity/providers";
  private static final Pattern PROVIDER_VARIABLE = Pattern.compile(PREFIX + "_IDENTITY_PROVIDERS_(\\d{1,3})_.+");
  private static final List<String> SETTINGS = List.of("/database/url", "/database/user", "/database/password", "/listen",
      "/identity/issuer", "/identity/loginUrl", "/identity/relyingParty/id", "/identity/relyingParty/name",
      "/identity/relyingParty/origins");
  private static final List<String> PROVIDER_SETTINGS = List.of("/name", "/clientId", "/clientSecret", "/authorizationUrl",
      "/tokenUrl", "/userInfoUrl", "/scopes");

  private final Map<String, String> variables = new TreeMap<>();

  SettingsEnvironment(Map<String, String> environment) {
    environment.forEach((name, value) -> {
      if (name.startsWith(PREFIX + "_") && !value.isEmpty()) {
        variables.put(name, value);
      }
    });
  }

  /**
   * Writes the value of every variable into the settings. A value that the settings already have is replaced.
   *
   * @param settings the settings to change
   * @throws UsageException when no setting has the name of a variable, or when a provider before the one of a variable
   * is missing
   */
  void writeTo(JsonObject settings) {
    List<String> pointers = new ArrayList<>(SETTINGS);
    List<Integer> positions = variables.keySet().stream().flatMap(name -> PROVIDER_VARIABLE.matcher(name).results()).map(
        name -> Integer.valueOf(name.group(1))).distinct().sorted().toList();
    for (int position : positions) {
      addProvider(settings, position);
      PROVIDER_SETTINGS.forEach(setting -> pointers.add(PROVIDERS + "/" + position + setting));
    }
    TreeSet<String> unknownNames = new TreeSet<>(variables.keySet());
    for (String pointer : pointers) {
      String name = PREFIX + pointer.replaceAll("([A-Z])", "_$1").replace('/', '_').toUpperCase(Locale.ROOT);
      if (unknownNames.remove(name)) {
        boolean isList = pointer.endsWith("/origins") || pointer.endsWith("/scopes");
        String value = variables.get(name);
        JsonPointer.from(pointer).writeJson(settings, isList ? new JsonArray(List.of(value.split("\\s*,\\s*"))) : value, true);
      }
    }
    if (!unknownNames.isEmpty()) {
      throw new UsageException("Environment variable '" + unknownNames.first() + "' has the name of no setting.");
    }
  }

  private void addProvider(JsonObject settings, int position) {
    JsonPointer pointer = JsonPointer.from(PROVIDERS);
    if (!(pointer.queryJson(settings) instanceof JsonArray)) {
      pointer.writeJson(settings, new JsonArray(), true);
    }
    JsonArray providers = (JsonArray) pointer.queryJson(settings);
    if (position > providers.size()) {
      throw new UsageException("Environment variables are set for the identity provider " + position + ", but the provider "
          + providers.size() + " is missing.");
    }
    if (position == providers.size()) {
      providers.add(new JsonObject());
    }
  }
}
