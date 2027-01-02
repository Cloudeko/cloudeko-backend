package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.Delivery;
import dev.cloudeko.backend.api.v1.Session;
import dev.cloudeko.backend.api.v1.Subject;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.client.Access;
import dev.cloudeko.backend.client.AccountCollection;
import dev.cloudeko.backend.client.AccountReference;
import dev.cloudeko.backend.client.Authentication;
import dev.cloudeko.backend.client.Backend;
import dev.cloudeko.backend.client.Collection;
import dev.cloudeko.backend.client.Collection.Type;
import dev.cloudeko.backend.client.Flow;
import dev.cloudeko.backend.client.RecordChange;
import dev.cloudeko.backend.client.Rule;
import dev.cloudeko.backend.client.Rule.Action;
import dev.cloudeko.backend.client.TextField;
import dev.cloudeko.backend.client.Watch;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public abstract class ApplicationPageDatabaseTest extends ClientDatabaseTest {

  private static final String[] ADMINISTRATOR = { "users.get", "users.create", "users.update", "users.manage", "roles.get",
      "roles.update", "roles.delete", "bindings.get", "bindings.create", "bindings.delete", "documents.get",
      "documents.update", "clients.get", "clients.create", "clients.update", "clients.delete" };

  private Authentication authentication;
  private AccountCollection<JsonObject> accounts;

  @BeforeEach
  void saveCollections() throws TimeoutException {
    authentication = connection.authentication();
    accounts = backend.accounts("users");
    backend.collections().save(
        new Collection("users")
            .setType(Type.ACCOUNT)
            .addField(new TextField("display_name").setMax(200))
            .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("users.get"))
            .addRule(new Rule(Action.CREATE).setPermission("users.create"))
            .addRule(new Rule(Action.UPDATE).setPermission("users.update"))
            .addRule(new Rule(Action.MANAGE).setPermission("users.manage"))
            .addRule(new Rule(Action.VIEW, Action.UPDATE).setFilter("id = {subject}")),
        new Collection("documents")
            .addField(new TextField("title").setRequired(true).setMax(200))
            .addRule(new Rule(Action.CREATE).setEveryAccount(true))
            .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("documents.get", "id"))
            .addRule(new Rule(Action.UPDATE).setPermission("documents.update", "id"))
            .addRule(new Rule(Action.DELETE).setPermission("documents.delete", "id")))
        .await(TIMEOUT);
    createPerson("anne");
    createPerson("ben");
  }

  private void createPerson(String id) throws TimeoutException {
    accounts.create(new JsonObject().put("id", id).put("username", id).put("email", id + "@example.com"), PASSWORD).save()
        .await(TIMEOUT);
  }

  private Backend signInAs(String id) throws TimeoutException {
    return connection.asSubject(signIn(id).getAccessToken());
  }

  private Backend signInAsAdministrator() throws TimeoutException {
    createRole("administrator", ADMINISTRATOR);
    backend.access().binding("administrator", "anne").create().await(TIMEOUT);
    return signInAs("anne");
  }

  private void createDocumentRoles() throws TimeoutException {
    createRole("viewer", "documents.get");
    createRole("owner", "documents.get", "documents.update", "documents.delete", "bindings.get", "bindings.create",
        "bindings.delete");
  }

  private String createDocument(Backend person) throws TimeoutException {
    return person.collection("documents").create(new JsonObject().put("title", "Handover")).save()
        .compose(document -> person.getSubject().compose(subject -> backend.collection("documents").record(document.getString(
            "id")).access().binding("owner", subject.getAccount()).create()).map(document.getString("id")))
        .await(TIMEOUT);
  }

  private List<String> findUsernames(Backend person, String search) throws TimeoutException {
    String text = search.toLowerCase(Locale.ROOT);
    return person.accounts("users").query().where(Filter.or(Filter.contains("username", text), Filter.contains("email",
        text))).orderBy("username").page(50, "").await(TIMEOUT).records().stream().map(account -> account.getString(
            "username"))
        .toList();
  }

  @Test
  void searchesForAccounts() throws TimeoutException {
    Backend administrator = signInAsAdministrator();

    assertThat(findUsernames(administrator, "AN")).containsExactly("anne");
    assertThat(findUsernames(administrator, "@example.com")).containsExactly("anne", "ben");
    assertThat(catchThrowable(() -> findUsernames(administrator, "*"))).isInstanceOf(IllegalArgumentException.class);
    assertFails(signInAs("ben").accounts("users").query().page(50, ""), GrpcStatus.PERMISSION_DENIED, "users.get");
  }

  @Test
  void createsAnAccountWithATemporaryPassword() throws TimeoutException {
    AccountCollection<JsonObject> users = signInAsAdministrator().accounts("users");

    users.create(new JsonObject().put("username", "eva").put("email", "eva@example.com"), PASSWORD).save()
        .compose(account -> users.record(account.getString("id")).requireNewPassword()).await(TIMEOUT);
    Flow flow = authentication.flows().start("sign-in").compose(newFlow -> newFlow.password("eva", PASSWORD)).await(TIMEOUT);

    assertThat(flow.getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
    assertThat(flow.newPassword("another long one").await(TIMEOUT).getStatus()).isEqualTo(Status.COMPLETE);
  }

  @Test
  void invitesAPersonWhoChoosesTheirFirstPassword() throws TimeoutException {
    AccountCollection<JsonObject> users = signInAsAdministrator().accounts("users");

    users.create(new JsonObject().put("username", "eva").put("email", "eva@example.com")).save().await(TIMEOUT);
    Flow codeFlow = authentication.flows().start("recover-password").compose(flow -> flow.sendCode("eva@example.com")).await(
        TIMEOUT);
    Delivery delivery = codeFlow.getDeliveries().getFirst();
    codeFlow.code(delivery.getCode()).compose(flow -> flow.newPassword(PASSWORD)).await(TIMEOUT);

    assertThat(delivery.getRecipient()).isEqualTo("eva@example.com");
    assertThat(signIn("eva").getAccessToken()).isNotEmpty();
  }

  @Test
  void disablesAnAccountOnlyWithThePermission() throws TimeoutException {
    AccountReference<JsonObject> ben = signInAsAdministrator().accounts("users").record("ben");
    AccountCollection<JsonObject> usersOfBen = signInAs("ben").accounts("users");

    assertFails(usersOfBen.record("anne").disable(), GrpcStatus.NOT_FOUND);
    assertFails(usersOfBen.record("ben").disable(), GrpcStatus.PERMISSION_DENIED);
    ben.disable().await(TIMEOUT);

    assertFails(authentication.flows().start("sign-in").compose(flow -> flow.password("ben", PASSWORD)),
        GrpcStatus.FAILED_PRECONDITION);
    ben.enable().await(TIMEOUT);
    assertThat(signIn("ben").getAccessToken()).isNotEmpty();
  }

  @Test
  void createsARoleFromThePermissionsOfTheAdministrator() throws TimeoutException {
    Backend administrator = signInAsAdministrator();

    assertThat(administrator.access().permissions().list().await(TIMEOUT)).containsExactlyInAnyOrder(ADMINISTRATOR);
    administrator.role("editor").setPermissions("documents.get", "documents.update").await(TIMEOUT);
    administrator.access().binding("editor", "ben").create().await(TIMEOUT);

    assertThat(signInAs("ben").access().hasPermission("documents.update").await(TIMEOUT)).isTrue();
    assertThat(administrator.role("editor").bindings().list().await(TIMEOUT)).extracting(Binding::getAccount)
        .containsExactly("ben");
    assertFails(administrator.role("editor").delete(), GrpcStatus.FAILED_PRECONDITION);
    assertFails(administrator.role("eraser").setPermissions("documents.delete"), GrpcStatus.PERMISSION_DENIED,
        "documents.delete");
  }

  @Test
  void showsPeopleTheirSessionsAndEndsTheOtherOnes() throws TimeoutException {
    Tokens laptop = signIn("ben");
    Tokens phone = signIn("ben");

    Backend ben = connection.asSubject(laptop.getAccessToken());
    Subject subject = ben.getSubject().await(TIMEOUT);
    AccountReference<JsonObject> account = accounts.record(subject.getAccount());
    List<Session> sessions = account.sessions().list().await(TIMEOUT);
    Future.all(sessions.stream().filter(session -> !session.getId().equals(subject.getSession())).map(session -> account
        .session(session.getId()).end()).toList()).await(TIMEOUT);

    assertThat(sessions).hasSize(2);
    assertThat(account.sessions().list().await(TIMEOUT)).extracting(Session::getId).containsExactly(subject.getSession());
    assertThat(ben.getSubject().await(TIMEOUT).getAccount()).isEqualTo("ben");
    assertFails(connection.asSubject(phone.getAccessToken()).getSubject(), GrpcStatus.UNAUTHENTICATED);
    assertFails(ben.accounts("users").record("ben").sessions().list(), GrpcStatus.PERMISSION_DENIED);
  }

  @Test
  void changesAPasswordAndEndsEverySession() throws TimeoutException {
    Tokens tokens = signIn("ben");

    Flow flow = authentication.flows().start("change-password", tokens.getAccessToken())
        .compose(newFlow -> newFlow.password(PASSWORD))
        .compose(verifiedFlow -> verifiedFlow.newPassword("another long one")).await(TIMEOUT);

    assertThat(flow.getStatus()).isEqualTo(Status.COMPLETE);
    assertFails(connection.asSubject(tokens.getAccessToken()).getSubject(), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void sharesADocumentWithAnotherPerson() throws TimeoutException {
    createDocumentRoles();
    Backend anne = signInAs("anne");
    Backend ben = signInAs("ben");
    String id = createDocument(anne);
    Access access = anne.collection("documents").record(id).access();

    assertThat(ben.collection("documents").query().count().await(TIMEOUT)).isZero();
    accounts.query().where("email = {}", "ben@example.com").first()
        .compose(account -> access.binding("viewer", account.getString("id")).create()).await(TIMEOUT);

    assertThat(ben.collection("documents").record(id).get().await(TIMEOUT).getString("title")).isEqualTo("Handover");
    assertThat(access.bindings().list().await(TIMEOUT)).extracting(Binding::getAccount, Binding::getRole)
        .containsExactlyInAnyOrder(tuple("anne", "owner"), tuple(
            "ben", "viewer"));
    assertThat(ben.collection("documents").record(id).access().permissions().list().await(TIMEOUT)).containsExactly(
        "documents.get");
    assertFails(ben.collection("documents").record(id).access().binding("viewer", "anne").create(),
        GrpcStatus.PERMISSION_DENIED);
    assertThat(access.binding("viewer", "ben").delete().await(TIMEOUT)).isTrue();
    assertThat(ben.collection("documents").query().count().await(TIMEOUT)).isZero();
  }

  @Test
  void findsNobodyToShareWithForAnUnknownAddress() throws TimeoutException {
    assertThat(accounts.query().where("email = {}", "nobody@example.com").first().await(TIMEOUT)).isNull();
  }

  @Test
  void registersAClientApplication() throws TimeoutException {
    Backend administrator = signInAsAdministrator();
    ClientApplication grafana = ClientApplication.newBuilder().setId("grafana").setDisplayName("Grafana").addRedirectUrls(
        "https://grafana.example.com/login/generic_oauth").addScopes("openid").build();

    administrator.clientApplications().create(grafana).save().await(TIMEOUT);
    String secret = administrator.clientApplication("grafana").renewSecret().await(TIMEOUT);

    assertThat(secret).isNotEmpty();
    assertThat(getIds(administrator.clientApplications().query().orderBy("display_name").page(50, "").await(TIMEOUT)
        .records())).containsExactly("grafana");
    assertThat(signInAs("ben").access().hasPermission("clients.get").await(TIMEOUT)).isFalse();
    assertFails(signInAs("ben").clientApplications().create(grafana.toBuilder().setId("wiki").build()).save(),
        GrpcStatus.PERMISSION_DENIED);
    assertThat(administrator.clientApplication("grafana").delete().await(TIMEOUT)).isTrue();
  }

  @Test
  void sendsChangesToTheBrowserUntilTheSessionEnds() throws TimeoutException {
    createDocumentRoles();
    String accessToken = signIn("anne").getAccessToken();
    createDocument(connection.asSubject(accessToken));
    HttpServer server = vertx.createHttpServer().requestHandler(createLiveListRouter(accessToken)).listen(0, "127.0.0.1")
        .await(TIMEOUT);
    HttpClient browser = vertx.createHttpClient(new HttpClientOptions().setDefaultPort(server.actualPort()).setDefaultHost(
        "127.0.0.1"));
    List<String> events = new CopyOnWriteArrayList<>();

    Future<Void> end = browser.request(HttpMethod.GET, "/documents/live").compose(HttpClientRequest::send).compose(
        response -> response.handler(chunk -> events.add(chunk.toString())).end());
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(events).anyMatch(event -> event.contains("Handover")));
    backend.collection("documents").query().update().set("title", "Night shift").save().await(TIMEOUT);
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(events).anyMatch(event -> event.contains("Night shift")));
    backend.collection("documents").query().delete().await(TIMEOUT);
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(events).anyMatch(event -> event.startsWith("event: remove")));
    accounts.record("anne").disable().await(TIMEOUT);

    end.await(TIMEOUT);
    assertThat(browser.request(HttpMethod.GET, "/documents/live").compose(HttpClientRequest::send).await(TIMEOUT)
        .statusCode()).isEqualTo(401);
  }

  private Router createLiveListRouter(String accessToken) {
    Router router = Router.router(vertx);
    router.get("/documents/live").handler(request -> {
      Backend person = connection.asSubject(accessToken);
      person.getSubject().onSuccess(_ -> sendDocuments(person, request.response())).onFailure(_ -> request.fail(401));
    });
    return router;
  }

  private void sendDocuments(Backend person, HttpServerResponse response) {
    Watch<JsonObject> watch = person.collection("documents").query().watch();
    response.setChunked(true).putHeader("Content-Type", "text/event-stream").writeHead();
    response.closeHandler(_ -> watch.close());
    watch.exceptionHandler(_ -> response.end());
    watch.handler(change -> {
      response.write(switch (change) {
        case RecordChange.Added(JsonObject document) -> "event: show\ndata: " + document.encode() + "\n\n";
        case RecordChange.Changed(JsonObject document) -> "event: show\ndata: " + document.encode() + "\n\n";
        case RecordChange.Removed(String id) -> "event: remove\ndata: " + id + "\n\n";
      });
      if (response.writeQueueFull()) {
        watch.pause();
        response.drainHandler(_ -> watch.resume());
      }
    });
  }
}
