package dev.cloudeko.backend;

import dev.cloudeko.backend.impl.BackendServiceImpl;
import io.vertx.core.Deployable;

/**
 * The backend service, which stores the records and accounts of an application, checks who can use them, and signs
 * people in.
 *
 * <p>
 * A {@code BackendService} is a Vert.x {@link Deployable}. It starts when it is deployed:
 *
 * <pre>{@code
 * BackendServiceOptions options = new BackendServiceOptions()
 *     .setDataDirectory("/var/lib/cloudeko/backend")
 *     .setSocket("/var/lib/cloudeko/backend/backend.sock")
 *     .setDatabase(new DatabaseOptions().setUrl("sqlite:backend.db"))
 *     .setListen("127.0.0.1:9110")
 *     .setIdentity(new IdentityOptions()
 *         .setIssuer("https://auth.example.com")
 *         .setLoginUrl("https://console.example.com/login")
 *         .setRelyingParty(new RelyingPartyOptions()
 *             .setId("example.com")
 *             .setName("Example")
 *             .setOrigins(List.of("https://console.example.com"))));
 *
 * vertx.deployVerticle(BackendService.create(options));
 * }</pre>
 *
 * <p>
 * Deploying the service first creates or upgrades its tables. The service then listens on two addresses:
 *
 * <ul>
 * <li>The Unix domain socket has the gRPC services of {@code cloudeko.backend.v1}, for the services on the same
 * machine.
 * <li>The HTTP address has the OpenID Connect endpoints, for browsers and other applications.
 * </ul>
 *
 * <p>
 * Undeploying the service closes both addresses and ends every connection.
 *
 * <p>
 * Only one service can use a database at a time. A second one would not report the writes of the first one to its
 * watches.
 */
public interface BackendService extends Deployable {

  /**
   * Creates a service. It starts when it is deployed.
   *
   * @param options the options of the service
   * @return the new service
   * @throws IllegalArgumentException when a required option is missing
   */
  static BackendService create(BackendServiceOptions options) {
    return new BackendServiceImpl(options);
  }
}
