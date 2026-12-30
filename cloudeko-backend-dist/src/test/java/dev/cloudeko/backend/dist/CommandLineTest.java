package dev.cloudeko.backend.dist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CommandLineTest {

  private List<String> split(String line) {
    return line == null ? List.of() : List.of(line.split(" "));
  }

  @Test
  void readsTheArguments() {
    assertThat(CommandLine.create(split("data b.sock s.json")))
        .isEqualTo(new CommandLine("data", "b.sock", Optional.of("s.json")));
  }

  @Test
  void readsTheArgumentsWithoutASettingsFile() {
    assertThat(CommandLine.create(split("data b.sock"))).isEqualTo(new CommandLine("data", "b.sock", Optional.empty()));
  }

  @ParameterizedTest
  @CsvSource({ ",Arguments are missing", "data,<SOCKET>", "data b.sock s.json x,x",
      "data b.sock s.json --verbose,--verbose", "--help,--help" })
  void saysWhatIsWrong(String line, String part) {
    assertThatExceptionOfType(UsageException.class).isThrownBy(() -> CommandLine.create(split(line)))
        .withMessageContaining(part);
  }

  @Test
  void refusesAnEmptyArgument() {
    assertThatExceptionOfType(UsageException.class).isThrownBy(() -> CommandLine.create(List.of("data", "", "s.json")))
        .withMessageContaining("<SOCKET>");
    assertThatExceptionOfType(UsageException.class).isThrownBy(() -> CommandLine.create(List.of("data", "b.sock", "")))
        .withMessageContaining("<SETTINGS_FILE>");
  }
}
