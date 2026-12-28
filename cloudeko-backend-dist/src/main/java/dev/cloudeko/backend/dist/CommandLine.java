package dev.cloudeko.backend.dist;

import java.util.List;

record CommandLine(String dataDirectory, String socket, String settingsFile) {

  static final String USAGE = """
      Usage:
        cloudeko-backend <DATA_DIR> <SOCKET> <SETTINGS_FILE>
      """;

  /**
   * Creates the command line from the arguments of the program.
   *
   * @throws UsageException when an argument is missing or unknown
   */
  static CommandLine create(List<String> arguments) {
    if (arguments.isEmpty()) {
      throw new UsageException("Arguments are missing.");
    }
    List<String> names = List.of("DATA_DIR", "SOCKET", "SETTINGS_FILE");
    for (String argument : arguments) {
      if (argument.startsWith("--")) {
        throw new UsageException("Option '" + argument + "' is unknown.");
      }
    }
    for (int index = 0; index < names.size(); index++) {
      if (index >= arguments.size() || arguments.get(index).isEmpty()) {
        throw new UsageException("Argument <" + names.get(index) + "> is missing.");
      }
    }
    if (arguments.size() > names.size()) {
      throw new UsageException("Argument '" + arguments.get(names.size()) + "' is not expected.");
    }
    return new CommandLine(arguments.get(0), arguments.get(1), arguments.get(2));
  }
}
