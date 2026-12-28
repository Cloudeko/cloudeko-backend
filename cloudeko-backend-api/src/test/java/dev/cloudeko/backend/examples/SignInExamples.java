package dev.cloudeko.backend.examples;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.api.v1.TransactionContext;
import dev.cloudeko.backend.api.v1.TransactionToken;
import dev.cloudeko.backend.client.AccountCollection;
import dev.cloudeko.backend.client.Backend;
import dev.cloudeko.backend.client.BackendConnection;
import dev.cloudeko.backend.client.Flow;
import dev.cloudeko.backend.examples.v1.User;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;

public class SignInExamples {

  private final BackendConnection connection;

  public SignInExamples(BackendConnection connection) {
    this.connection = connection;
  }

  public Future<Tokens> signIn(String username, String password, String code) {
    return connection.authentication().flows().start("sign-in")
        .compose(flow -> flow.password(username, password))
        .compose(flow -> flow.getStatus() == AuthenticationFlow.Status.NEEDS_SECOND_FACTOR
            ? flow.totp(code)
            : Future.succeededFuture(flow))
        .map(Flow::getTokens);
  }

  public Future<Flow> submit(String flowId, JsonObject form) {
    return connection.authentication().flow(flowId).get().compose(flow -> switch (flow.getStatus()) {
      case NEEDS_FIRST_FACTOR -> flow.password(form.getString("username"), form.getString("password"));
      case NEEDS_SECOND_FACTOR -> flow.totp(form.getString("code"));
      case NEEDS_NEW_PASSWORD -> flow.newPassword(form.getString("password"));
      default -> Future.succeededFuture(flow);
    });
  }

  public Future<TransactionToken> authorize(String accessToken, String path, String address) {
    TransactionContext context = TransactionContext.newBuilder().setScope(path).setAddress(address).build();
    return connection.authentication().issueTransactionToken(accessToken, context);
  }

  public Future<Void> addAccount(String token, String username, String password) {
    AccountCollection<User> users = connection.asSubject(token).accounts(User.getDefaultInstance());
    return users.create(User.newBuilder().setUsername(username).build(), password).save()
        .compose(user -> users.record(user.getId()).requireNewPassword());
  }

  public Future<Void> seedAdministrator(String password) {
    Backend backend = connection.asService();
    User administrator = User.newBuilder().setId("administrator").setUsername("administrator").build();
    return backend.role("administrator").setPermissions("users.get", "users.create", "users.update", "users.delete")
        .compose(_ -> backend.accounts(User.getDefaultInstance()).createIfAbsent(administrator, password).save())
        .compose(_ -> backend.access().binding("administrator", "administrator").create());
  }

  public Future<Void> signOutEverywhere(String token, String account) {
    return connection.asSubject(token).accounts(User.getDefaultInstance()).record(account).sessions().end();
  }

  public Future<Boolean> endSession(String token, String account, String session) {
    return connection.asSubject(token).accounts(User.getDefaultInstance()).record(account).session(session).end();
  }

  public Future<Boolean> deleteLostAuthenticator(String token, String account, String factor) {
    return connection.asSubject(token).accounts(User.getDefaultInstance()).record(account).factor(factor).delete();
  }

  public Future<Void> makeAdministrator(String token, String account) {
    return connection.asSubject(token).access().binding("administrator", account).create();
  }

  public Future<String> addGrafana(String token) {
    Backend backend = connection.asSubject(token);
    ClientApplication grafana = ClientApplication.newBuilder()
        .setId("grafana")
        .setDisplayName("Grafana")
        .addRedirectUrls("https://grafana.example.com/login/generic_oauth")
        .addScopes("openid")
        .addScopes("profile")
        .build();
    return backend.clientApplications().create(grafana).save()
        .compose(_ -> backend.clientApplication("grafana").renewSecret());
  }
}
