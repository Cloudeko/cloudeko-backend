package dev.cloudeko.backend.database.impl;

import dev.cloudeko.backend.database.internal.SqlDatabase;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

record Migration(String source, String folder, String version) {

  List<String> readStatements(SqlDatabase database) {
    String file = folder + "/" + version + "/" + database.getScheme() + "/V" + version + ".sql";
    try (InputStream resource = Migration.class.getClassLoader().getResourceAsStream(file)) {
      if (resource == null) {
        throw new IllegalStateException("Migration '" + file + "' is missing.");
      }
      String script = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
      Stream<String> lines = script.lines().filter(line -> !line.startsWith("--") && !line.strip().equals("GO"));
      String body = lines.collect(Collectors.joining("\n"));
      Stream<String> statements = Arrays.stream(body.split("\\n\\s*\\n")).map(String::strip);
      return statements.filter(statement -> !statement.isEmpty()).toList();
    } catch (IOException failure) {
      throw new UncheckedIOException("Migration '" + file + "' cannot be read.", failure);
    }
  }
}
