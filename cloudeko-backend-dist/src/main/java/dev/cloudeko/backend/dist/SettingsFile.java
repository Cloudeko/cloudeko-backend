package dev.cloudeko.backend.dist;

import com.fasterxml.jackson.core.JacksonException;
import dev.cloudeko.backend.BackendServiceOptions;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

class SettingsFile {

  private static final Set<String> NAMES = Set.of("database", "listen", "identity");
  private static final Set<String> IDENTITY_NAMES = Set.of("issuer", "loginUrl", "relyingParty", "providers");

  private final Path path;

  SettingsFile(Path path) {
    this.path = path;
  }

  BackendServiceOptions read() {
    JsonObject settings = parse();
    Set<String> unknownNames = new TreeSet<>(settings.fieldNames());
    unknownNames.removeAll(NAMES);
    if (settings.getValue("identity") instanceof JsonObject identity) {
      identity.fieldNames().stream().filter(name -> !IDENTITY_NAMES.contains(name)).forEach(name -> unknownNames.add(
          "identity." + name));
    }
    if (!unknownNames.isEmpty()) {
      throw new UsageException("Settings file '" + path + "' has the unknown setting"
          + " '" + unknownNames.iterator().next()
          + "'.");
    }
    return new BackendServiceOptions(settings);
  }

  private JsonObject parse() {
    try {
      return new JsonObject(Files.readString(path));
    } catch (IOException _) {
      throw new UsageException("Settings file '" + path + "' cannot be read.");
    } catch (DecodeException failure) {
      throw new UsageException("Settings file '" + path + "' does not contain a JSON object" + (failure
          .getCause() instanceof JacksonException cause && cause.getLocation() != null
              ? ", see line " + cause.getLocation().getLineNr() + "."
              : "."));
    }
  }
}
