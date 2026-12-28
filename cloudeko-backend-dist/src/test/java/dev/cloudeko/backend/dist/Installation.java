package dev.cloudeko.backend.dist;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

record Installation(Path folder) {

  Path getDataDirectory() {
    return folder.resolve("data");
  }

  Path getSocket() {
    return folder.resolve("backend.sock");
  }

  Path settingsFile() {
    return folder.resolve("settings.json");
  }

  JsonObject createSettings() throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      String address = "127.0.0.1:" + socket.getLocalPort();
      return new JsonObject().put("database", new JsonObject().put("url", "sqlite:backend.db")).put("listen", address)
          .put("identity", new JsonObject().put("issuer", "http://" + address).put("loginUrl",
              "https://console.example.com/login").put("relyingParty",
                  new JsonObject().put("id", "example.com").put(
                      "name", "Plant").put("origins", new JsonArray().add("https://console.example.com"))));
    }
  }

  List<String> write(JsonObject settings) throws IOException {
    Files.writeString(settingsFile(), settings.encodePrettily());
    return List.of(getDataDirectory().toString(), getSocket().toString(), settingsFile().toString());
  }
}
