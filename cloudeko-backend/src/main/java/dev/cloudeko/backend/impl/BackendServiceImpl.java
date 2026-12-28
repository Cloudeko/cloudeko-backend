package dev.cloudeko.backend.impl;

import com.google.crypto.tink.Aead;
import dev.cloudeko.backend.BackendService;
import dev.cloudeko.backend.BackendServiceOptions;
import dev.cloudeko.backend.DatabaseOptions;
import dev.cloudeko.backend.IdentityOptions;
import dev.cloudeko.backend.access.impl.IamServerImpl;
import dev.cloudeko.backend.access.impl.RootKeyFile;
import dev.cloudeko.backend.access.internal.KeyClient;
import dev.cloudeko.backend.database.impl.MariaDatabase;
import dev.cloudeko.backend.database.impl.Migrator;
import dev.cloudeko.backend.database.impl.PostgresDatabase;
import dev.cloudeko.backend.database.impl.SqlServerDatabase;
import dev.cloudeko.backend.database.impl.SqliteDatabase;
import dev.cloudeko.backend.database.internal.SqlDatabase;
import dev.cloudeko.iam.AuthenticationOptions;
import dev.cloudeko.iam.IamOptions;
import dev.cloudeko.iam.KeyOptions;
import dev.cloudeko.iam.ProviderOptions;
import dev.cloudeko.iam.RelyingPartyOptions;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.FileSystemException;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.oauth2.OAuth2Auth;
import io.vertx.ext.auth.oauth2.OAuth2Options;
import io.vertx.sqlclient.Pool;
import java.lang.System.Logger.Level;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

public class BackendServiceImpl implements BackendService {

  private static final System.Logger LOGGER = System.getLogger(BackendServiceImpl.class.getName());

  private final BackendServiceOptions options;
  private final Path dataDirectory;
  private final SqlDatabase database;
  private final Deque<Supplier<Future<Void>>> closeActions = new ArrayDeque<>();

  public BackendServiceImpl(BackendServiceOptions options) {
    JsonObject fields = options.toJson();
    for (String field : List.of("dataDirectory", "socket", "database", "listen", "identity")) {
      if (!fields.containsKey(field)) {
        throw new IllegalArgumentException("Field '" + field + "' is missing.");
      }
    }
    this.options = new BackendServiceOptions(options);
    this.dataDirectory = Path.of(options.getDataDirectory()).toAbsolutePath().normalize();
    this.database = createDatabase(options.getDatabase());
  }

  @Override
  public Future<?> deploy(Context context) {
    Vertx vertx = context.owner();
    return vertx.fileSystem().mkdirs(dataDirectory.toString())
        .recover(failure -> Future.failedFuture(new FileSystemException("Data folder '" + dataDirectory
            + "' cannot be created: " + failure.getMessage(), failure)))
        .compose(_ -> new RootKeyFile(vertx, dataDirectory.resolve("root-key.json")).read())
        .compose(rootKey -> start(context, rootKey))
        .onSuccess(_ -> LOGGER.log(Level.INFO, () -> "The backend service listens on '" + options.getSocket() + "' and '"
            + options.getListen() + "'."))
        .recover(failure -> undeploy(context).transform(_ -> Future.failedFuture(failure)));
  }

  @Override
  public Future<?> undeploy(Context context) {
    Future<Void> completion = Future.succeededFuture();
    while (!closeActions.isEmpty()) {
      completion = completion.eventually(closeActions.pop());
    }
    return completion;
  }

  private SqlDatabase createDatabase(DatabaseOptions database) {
    if (database.getUrl() == null) {
      throw new IllegalArgumentException("Field 'database.url' is missing.");
    }
    String scheme = database.getUrl().substring(0, Math.max(database.getUrl().indexOf(':'), 0));
    return switch (scheme.toLowerCase(Locale.ROOT)) {
      case PostgresDatabase.SCHEME -> new PostgresDatabase(database);
      case MariaDatabase.SCHEME -> new MariaDatabase(database);
      case SqlServerDatabase.SCHEME -> new SqlServerDatabase(database);
      case SqliteDatabase.SCHEME -> new SqliteDatabase(database, dataDirectory);
      default -> throw new IllegalArgumentException("Field 'database.url' must have one of the schemes 'postgresql',"
          + " 'mariadb', 'sqlserver', 'sqlite'.");
    };
  }

  private Future<?> start(Context context, Aead rootKey) {
    Vertx vertx = context.owner();
    Pool pool = database.createPool(vertx);
    closeActions.push(pool::close);
    IamServerImpl iam = new IamServerImpl(database, new IamOptions().setKeyOptions(new KeyOptions().setRoot(rootKey))
        .setAuthenticationOptions(createAuthenticationOptions(vertx)));
    return new Migrator(vertx, pool, database).migrate().compose(_ -> iam.deploy(context)).compose(_ -> {
      closeActions.push(() -> iam.undeploy(context).mapEmpty());
      BackendServer server = new BackendServer(context, options, database, pool, iam, rootKey);
      closeActions.push(server::close);
      return server.start();
    });
  }

  private AuthenticationOptions createAuthenticationOptions(Vertx vertx) {
    IdentityOptions identity = options.getIdentity();
    AuthenticationOptions authentication = new AuthenticationOptions()
        .setMacKey(KeyClient.SESSIONS)
        .setEncryptionKey(KeyClient.FACTORS)
        .setAccessTokenKey(KeyClient.ACCESS_TOKENS)
        .setIssuer(identity.getIssuer())
        .setRelyingPartyOptions(new RelyingPartyOptions()
            .setId(identity.getRelyingParty().getId())
            .setName(identity.getRelyingParty().getName())
            .setOrigins(identity.getRelyingParty().getOrigins()));
    identity.getProviders().forEach(provider -> authentication.addProvider(new ProviderOptions()
        .setName(provider.getName())
        .setRedirectUri(identity.getIssuer() + "/callback/" + provider.getName())
        .setScopes(provider.getScopes())
        .setAuth(OAuth2Auth.create(vertx, new OAuth2Options()
            .setClientId(provider.getClientId())
            .setClientSecret(provider.getClientSecret())
            .setAuthorizationPath(provider.getAuthorizationUrl())
            .setTokenPath(provider.getTokenUrl())
            .setUserInfoPath(provider.getUserInfoUrl())))));
    return authentication;
  }
}
