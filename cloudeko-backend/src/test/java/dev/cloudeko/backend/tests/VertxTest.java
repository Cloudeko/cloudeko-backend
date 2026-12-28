package dev.cloudeko.backend.tests;

import io.vertx.core.Vertx;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

public abstract class VertxTest {

  protected static final Duration TIMEOUT = Duration.ofSeconds(60);

  protected Vertx vertx;

  @BeforeEach
  void startVertx() {
    vertx = Vertx.vertx();
  }

  @AfterEach
  void closeVertx() throws TimeoutException {
    vertx.close().await(TIMEOUT);
  }
}
