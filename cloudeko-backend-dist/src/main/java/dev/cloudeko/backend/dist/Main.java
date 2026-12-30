package dev.cloudeko.backend.dist;

import dev.cloudeko.backend.BackendService;
import dev.cloudeko.backend.BackendServiceOptions;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import sun.misc.Signal;

public class Main {

  private static final int FAILURE_EXIT_CODE = 1;
  private static final int USAGE_EXIT_CODE = 2;
  private static final int SIGNAL_EXIT_CODE_BASE = 128;

  private final PrintStream errors;
  private final Map<String, String> environment;

  Main(PrintStream errors, Map<String, String> environment) {
    this.errors = errors;
    this.environment = environment;
  }

  public static void main(String[] arguments) {
    System.exit(new Main(System.err, System.getenv()).run(List.of(arguments)));
  }

  /**
   * Runs the command and returns the exit code: 0 when it succeeds, 1 when it fails, and 2 when the arguments or the
   * settings are not valid.
   */
  int run(List<String> arguments) {
    CommandLine commandLine;
    try {
      commandLine = CommandLine.create(arguments);
    } catch (UsageException failure) {
      errors.println(failure.getMessage());
      errors.print(CommandLine.USAGE);
      return USAGE_EXIT_CODE;
    }
    try {
      serve(commandLine);
      return 0;
    } catch (UsageException | IllegalArgumentException failure) {
      errors.println(failure.getMessage());
      return USAGE_EXIT_CODE;
    } catch (CompletionException failure) {
      errors.println(failure.getCause().getMessage());
      return failure.getCause() instanceof UsageException ? USAGE_EXIT_CODE : FAILURE_EXIT_CODE;
    }
  }

  private void serve(CommandLine arguments) {
    JsonObject settings = arguments.settingsFile().map(file -> new SettingsFile(Path.of(file)).read()).orElseGet(
        JsonObject::new);
    new SettingsEnvironment(environment).writeTo(settings);
    BackendService service = BackendService.create(new BackendServiceOptions(settings).setDataDirectory(arguments
        .dataDirectory()).setSocket(arguments.socket()));
    Promise<Void> shutdown = Promise.promise();
    stopOnSignal(new Signal("INT"), shutdown);
    stopOnSignal(new Signal("TERM"), shutdown);
    Vertx vertx = Vertx.vertx();
    try {
      vertx.deployVerticle(service).compose(deployment -> shutdown.future().compose(_ -> vertx.undeploy(deployment)))
          .toCompletionStage().toCompletableFuture().join();
    } finally {
      vertx.close().toCompletionStage().toCompletableFuture().join();
    }
  }

  private void stopOnSignal(Signal signal, Promise<Void> shutdown) {
    Signal.handle(signal, _ -> {
      if (!shutdown.tryComplete()) {
        Runtime.getRuntime().halt(SIGNAL_EXIT_CODE_BASE + signal.getNumber());
      }
    });
  }
}
