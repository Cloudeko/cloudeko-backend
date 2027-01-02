package dev.cloudeko.backend.dist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.client.Access;
import dev.cloudeko.backend.client.BackendClient;
import dev.cloudeko.backend.client.BackendClientOptions;
import dev.cloudeko.backend.client.BackendConnection;
import dev.cloudeko.backend.client.Collection;
import dev.cloudeko.backend.client.Flow;
import dev.cloudeko.backend.client.JsonField;
import dev.cloudeko.backend.client.NumberField;
import dev.cloudeko.backend.client.RecordChange;
import dev.cloudeko.backend.client.Rule;
import dev.cloudeko.backend.client.SelectField;
import dev.cloudeko.backend.client.ServiceBackend;
import dev.cloudeko.backend.client.TextField;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.User;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.handler.codec.http.QueryStringEncoder;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.io.TempDirDeletionStrategy;

class NativeBinaryIT {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private final Path binary = Path.of(System.getProperty("cloudeko.backend.binary"));
  private final Vertx vertx = Vertx.vertx();
  private final HttpClient http = vertx.createHttpClient();

  @TempDir(deletionStrategy = TempDirDeletionStrategy.IgnoreFailures.class)
  private Path folder;

  private Process process;

  @AfterEach
  void stopBinary() throws Exception {
    vertx.close().await(TIMEOUT);
    if (process != null) {
      process.destroyForcibly();
      process.onExit().get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
    }
  }

  private Process launch(List<String> arguments, Map<String, String> environment) throws IOException {
    List<String> command = new ArrayList<>(List.of(binary.toString()));
    command.addAll(arguments);
    ProcessBuilder builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT);
    builder.environment().putAll(environment);
    return builder.start();
  }

  private JsonObject start(Installation installation) throws IOException {
    JsonObject settings = installation.createSettings();
    process = launch(installation.write(settings), Map.of());
    await().atMost(TIMEOUT).until(() -> Files.exists(installation.getSocket()));
    return settings;
  }

  private JsonObject get(String url) throws TimeoutException {
    return http.request(new RequestOptions().setAbsoluteURI(url)).compose(HttpClientRequest::send).compose(
        HttpClientResponse::body).map(Buffer::toJsonObject).await(TIMEOUT);
  }

  private HttpClientResponse sendInBrowser(HttpMethod method, String url, String cookie, String body) throws TimeoutException {
    RequestOptions options = new RequestOptions().setMethod(method).setAbsoluteURI(url).putHeader("Cookie", cookie)
        .putHeader("Content-Type", "application/x-www-form-urlencoded");
    HttpClientResponse response = http.request(options).compose(request -> request.send(body)).compose(
        reply -> reply.body().map(reply)).await(TIMEOUT);
    assertThat(response.statusCode()).isLessThan(400);
    return response;
  }

  private JsonObject post(String url, Map<String, String> form) throws TimeoutException {
    QueryStringEncoder body = new QueryStringEncoder("");
    form.forEach(body::addParam);
    RequestOptions options = new RequestOptions().setMethod(HttpMethod.POST).setAbsoluteURI(url).putHeader("Content-Type",
        "application/x-www-form-urlencoded");
    return http.request(options).compose(request -> request.send(body.toString().substring(1))).compose(
        HttpClientResponse::body).map(Buffer::toJsonObject).await(TIMEOUT);
  }

  @Test
  void exitsWithTwoWithoutArguments() throws Exception {
    process = launch(List.of(), Map.of());

    assertThat(process.onExit().get(TIMEOUT.toSeconds(), TimeUnit.SECONDS).exitValue()).isEqualTo(2);
  }

  @Test
  @EnabledOnOs({ OS.LINUX, OS.MAC })
  void exitsWithZeroAndDeletesItsSocketOnSigterm() throws Exception {
    Installation installation = new Installation(folder);
    start(installation);

    process.destroy();

    assertThat(process.onExit().get(TIMEOUT.toSeconds(), TimeUnit.SECONDS).exitValue()).isZero();
    assertThat(installation.getSocket()).doesNotExist();
  }

  @Test
  void readsItsSettingsFromItsEnvironment() throws Exception {
    Installation installation = new Installation(folder);
    Map<String, String> environment = installation.createEnvironment();

    process = launch(List.of(installation.getDataDirectory().toString(), installation.getSocket().toString()), environment);
    await().atMost(TIMEOUT).until(() -> Files.exists(installation.getSocket()));

    String issuer = environment.get("CLOUDEKO_BACKEND_IDENTITY_ISSUER");
    assertThat(get(issuer + "/.well-known/openid-configuration").getString("issuer")).isEqualTo(issuer);
  }

  @Test
  void servesACollectionThatHasNoProtoFile() throws Exception {
    Installation installation = new Installation(folder);
    start(installation);
    ServiceBackend backend = BackendClient
        .create(vertx, new BackendClientOptions().setSocket(installation.getSocket().toString()))
        .connect("plant").await(TIMEOUT).asService();
    Collection pumps = new Collection("pumps").addField(new TextField("name").setRequired(true).setMax(200)).addField(
        new NumberField("pressure").setMin(0)).addField(new SelectField("state", "running", "stopped")).addField(
            new JsonField("labels"))
        .addRule(new Rule(Rule.Action.LIST).setPermission("pumps.get"));

    backend.collections().save(pumps).await(TIMEOUT);
    backend.collection("pumps").create(new JsonObject().put("id", "p1").put("name", "Boiler").put("pressure", 2.5).put(
        "state", "running").put("labels", new JsonObject().put("hall", 3))).save().await(TIMEOUT);
    backend.collections().save(pumps.addField(new TextField("site").setMax(50))).await(TIMEOUT);
    JsonObject pump = backend.collection("pumps").record("p1").update().set("site", "north").number("pressure")
        .increment(1.5).save().await(TIMEOUT);

    assertThat(pump.getDouble("pressure")).isEqualTo(4);
    assertThat(pump.getString("site")).isEqualTo("north");
    assertThat(pump.getJsonObject("labels")).isEqualTo(new JsonObject().put("hall", 3));
  }

  @Test
  void signsInACommandLineTool() throws Exception {
    Installation installation = new Installation(folder);
    String issuer = start(installation).getJsonObject("identity").getString("issuer");
    BackendConnection connection = BackendClient
        .create(vertx, new BackendClientOptions().setSocket(installation.getSocket().toString()))
        .connect("plant").await(TIMEOUT);
    ServiceBackend backend = connection.asService();
    backend.collections().save(User.getDefaultInstance()).await(TIMEOUT);
    backend.accounts(User.getDefaultInstance()).create(User.newBuilder().setId("anne").setUsername("anne").build(),
        "correct horse").save().await(TIMEOUT);
    backend.role("reader").setPermissions("users.get").await(TIMEOUT);
    backend.access().binding("reader", "anne").create().await(TIMEOUT);
    backend.clientApplications().create(ClientApplication.newBuilder().setId("plant").setPublic(true).setDeviceSignIn(true)
        .addScopes("openid").build()).save().await(TIMEOUT);

    JsonObject codes = post(issuer + "/oauth2/device_authorization", Map.of("client_id", "plant", "scope", "openid"));
    HttpClientResponse page = sendInBrowser(HttpMethod.GET, codes.getString("verification_uri_complete"), "", "");
    HttpClientResponse confirmation = sendInBrowser(HttpMethod.POST, codes.getString("verification_uri"), page.getHeader(
        "Set-Cookie"), "user_code=" + codes.getString("user_code"));
    String flowId = new QueryStringDecoder(confirmation.getHeader("Location")).parameters().get("flow").getFirst();
    Flow flow = connection.authentication().flow(flowId).get().compose(newFlow -> newFlow.password("anne",
        "correct horse")).await(TIMEOUT);
    sendInBrowser(HttpMethod.GET, flow.getRedirectUrl(), confirmation.getHeader("Set-Cookie"), "");
    JsonObject tokens = post(issuer + "/oauth2/token", Map.of("client_id", "plant", "device_code", codes.getString(
        "device_code"), "grant_type", "urn:ietf:params:oauth:grant-type:device_code"));

    assertThat(tokens.getString("id_token")).isNotEmpty();
    assertThat(connection.asSubject(tokens.getString("access_token")).accounts(User.getDefaultInstance()).record("anne")
        .get().await(TIMEOUT).getUsername()).isEqualTo("anne");
  }

  @Test
  void servesRecordsAccountsAndOpenIdConnect() throws Exception {
    Installation installation = new Installation(folder);
    JsonObject settings = start(installation);
    String socket = installation.getSocket().toString();
    BackendConnection connection = BackendClient.create(vertx, new BackendClientOptions().setSocket(socket)).connect(
        "alarm").await(TIMEOUT);
    ServiceBackend backend = connection.asService();
    backend.collections().save(Project.getDefaultInstance(), Alarm.getDefaultInstance(), User.getDefaultInstance()).await(
        TIMEOUT);

    backend.batch().add(backend.collection(Project.getDefaultInstance()).create(Project.newBuilder().setId("ledger")
        .setDisplayName("Ledger").setState(Project.State.ACTIVE).build()))
        .add(backend.accounts(User.getDefaultInstance()).create(User.newBuilder().setId("anne").setUsername("anne").build(),
            "correct horse"))
        .send().await(TIMEOUT);
    Access ledger = backend.collection(Project.getDefaultInstance()).record("ledger").access();
    backend.role("editor").setPermissions("alarms.get", "alarms.update").await(TIMEOUT);
    ledger.binding("editor", "anne").create().await(TIMEOUT);
    assertThat(ledger.bindings().list().await(TIMEOUT)).extracting(Binding::getAccount).containsExactly("anne");
    backend.collection(Alarm.getDefaultInstance()).create(Alarm.newBuilder().setId("a1").setProjectId("ledger")
        .setSignal("boiler/temp").setState(Alarm.State.ACTIVE).build()).save().await(TIMEOUT);
    List<RecordChange<Alarm>> changes = new CopyOnWriteArrayList<>();
    List<String> events = new CopyOnWriteArrayList<>();
    backend.collection(Alarm.getDefaultInstance()).query().watch().handler(changes::add);
    backend.trigger(Alarm.getDefaultInstance(), "publish").start(event -> {
      events.add(event.account());
      return Future.succeededFuture();
    }).await(TIMEOUT);
    await().atMost(TIMEOUT).until(() -> changes.size() == 1);

    Flow flow = connection.authentication().flows().start("sign-in").compose(newFlow -> newFlow.password("anne",
        "correct horse")).await(TIMEOUT);
    Alarm changedAlarm = connection.asSubject(flow.getTokens().getAccessToken()).collection(Alarm.getDefaultInstance())
        .record("a1").update().string("acknowledged_by").setSubject().time("acknowledge_time").setNow().save().await(
            TIMEOUT);

    assertThat(changedAlarm.getAcknowledgedBy()).isEqualTo("anne");
    await().atMost(TIMEOUT).until(() -> changes.size() == 2);
    await().atMost(TIMEOUT).untilAsserted(() -> assertThat(events).containsExactly("", "anne"));
    Tokens tokens = flow.getTokens();
    Flow totpFlow = connection.authentication().flows().start("add-totp", tokens.getAccessToken()).await(TIMEOUT);
    String secret = new QueryStringDecoder(totpFlow.getChallenges().getFirst().getTotpUri()).parameters().get("secret")
        .getFirst();
    TimeBasedOneTimePasswordGenerator generator = new TimeBasedOneTimePasswordGenerator();
    SecretKey key = new SecretKeySpec(new Base32().decode(secret), generator.getAlgorithm());
    String code = generator.generateOneTimePasswordString(key, Instant.now());
    String nextCode = generator.generateOneTimePasswordString(key, Instant.now().plus(generator.getTimeStep()));
    assertThat(totpFlow.totp(code).await(TIMEOUT).getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(connection.authentication().flows().start("sign-in").compose(newFlow -> newFlow.password("anne",
        "correct horse")).compose(newFlow -> newFlow.totp(nextCode)).await(TIMEOUT).getStatus()).isEqualTo(
            Status.COMPLETE);
    String issuer = settings.getJsonObject("identity").getString("issuer");
    JsonObject discovery = get(issuer + "/.well-known/openid-configuration");
    assertThat(discovery.getString("issuer")).isEqualTo(issuer);
    assertThat(get(discovery.getString("jwks_uri")).getJsonArray("keys")).isNotEmpty();
  }
}
