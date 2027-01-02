package dev.cloudeko.backend.tests.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import com.google.protobuf.ByteString;
import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Factor;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.api.v1.Role;
import dev.cloudeko.backend.api.v1.Session;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.api.v1.TransactionContext;
import dev.cloudeko.backend.api.v1.TransactionToken;
import dev.cloudeko.backend.client.Access;
import dev.cloudeko.backend.client.AccountReference;
import dev.cloudeko.backend.client.Authentication;
import dev.cloudeko.backend.client.Backend;
import dev.cloudeko.backend.client.FactorReference;
import dev.cloudeko.backend.client.Flow;
import dev.cloudeko.backend.client.RoleReference;
import dev.cloudeko.backend.client.ServiceBackend;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.Secret;
import dev.cloudeko.backend.examples.v1.User;
import io.vertx.core.json.JsonObject;
import io.vertx.grpc.common.GrpcStatus;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public abstract class AccountClientDatabaseTest extends ClientDatabaseTest {

  private Authentication authentication;

  @BeforeEach
  void createAnne() throws TimeoutException {
    authentication = connection.authentication();
    createAccount("anne");
    createRole("editor", "projects.get", "alarms.get", "alarms.update", "alarms.export");
  }

  private Backend signInAsAnne() throws TimeoutException {
    return connection.asSubject(signIn("anne").getAccessToken());
  }

  @Test
  void grantsAndRevokesARoleOnARecord() throws TimeoutException {
    Access access = projects.record("ledger").access();
    projects.create(createProject("orders")).save().await(TIMEOUT);
    access.binding("editor", "anne").create().await(TIMEOUT);
    access.binding("editor", "anne").create().await(TIMEOUT);
    Backend anne = signInAsAnne();
    Access ledgerAccess = anne.collection(Project.getDefaultInstance()).record("ledger").access();

    assertThat(access.bindings().list().await(TIMEOUT)).extracting(Binding::getAccount).containsExactly(
        "anne");
    assertThat(ledgerAccess.hasPermission("alarms.export").await(TIMEOUT)).isTrue();
    assertThat(ledgerAccess.hasPermission("secrets.delete").await(TIMEOUT)).isFalse();
    assertFails(ledgerAccess.hasPermission("secrets.steal"), GrpcStatus.INVALID_ARGUMENT, "'secrets.steal'");
    assertThat(ledgerAccess.permissions().list().await(TIMEOUT)).containsExactlyInAnyOrder("projects.get", "alarms.get",
        "alarms.update", "alarms.export");
    assertThat(getIds(anne.collection(Project.getDefaultInstance()).query().page(10, "").await(TIMEOUT).records()))
        .containsExactly("ledger");
    assertThat(anne.access().hasPermission("alarms.export").await(TIMEOUT)).isFalse();
    assertThat(access.binding("editor", "anne").delete().await(TIMEOUT)).isTrue();
    assertThat(access.binding("editor", "anne").delete().await(TIMEOUT)).isFalse();
    assertThat(ledgerAccess.permissions().list().await(TIMEOUT)).isEmpty();
  }

  @Test
  void grantsARoleOnTheWholeInstallation() throws TimeoutException {
    backend.access().binding("editor", "anne").create().await(TIMEOUT);
    projects.create(createProject("orders")).save().await(TIMEOUT);
    Backend anne = signInAsAnne();

    assertThat(anne.collection(Project.getDefaultInstance()).query().count().await(TIMEOUT)).isEqualTo(2);
    assertThat(anne.access().permissions().list().await(TIMEOUT)).contains("alarms.export");
    assertThat(backend.access().bindings().list().await(TIMEOUT)).hasSize(1);
    assertThat(projects.record("ledger").access().binding("editor", "anne").delete().await(TIMEOUT)).isFalse();
    assertThat(backend.access().binding("editor", "anne").delete().await(TIMEOUT)).isTrue();
    assertThat(anne.collection(Project.getDefaultInstance()).query().count().await(TIMEOUT)).isZero();
  }

  @Test
  void keepsAPersonFromWhatNoRoleAllows() throws TimeoutException {
    Backend anne = signInAsAnne();
    createAlarm("a1");

    assertFails(anne.collection(Alarm.getDefaultInstance()).record("a1").update().set("signal", "x").save(),
        GrpcStatus.PERMISSION_DENIED);
    assertFails(anne.accounts(User.getDefaultInstance()).create(User.newBuilder().setUsername("bob").build()).save(),
        GrpcStatus.PERMISSION_DENIED);
    assertFails(anne.access().binding("editor", "anne").create(), GrpcStatus.PERMISSION_DENIED);
    assertFails(anne.accounts(User.getDefaultInstance()).record("anne").setPassword("another horse"),
        GrpcStatus.PERMISSION_DENIED);
    assertFails(anne.accounts(User.getDefaultInstance()).record("anne").sessions().list(), GrpcStatus.PERMISSION_DENIED);
  }

  @Test
  void administersAnAccount() throws TimeoutException {
    AccountReference<User> anne = users.record("anne");
    Tokens firstTokens = signIn("anne");
    Tokens secondTokens = signIn("anne");

    assertThat(anne.sessions().list().await(TIMEOUT)).extracting(Session::getId).containsExactlyInAnyOrder(firstTokens
        .getSession(), secondTokens.getSession());
    assertThat(anne.session(firstTokens.getSession()).end().await(TIMEOUT)).isTrue();
    assertThat(anne.session(firstTokens.getSession()).end().await(TIMEOUT)).isFalse();
    assertFails(connection.asSubject(firstTokens.getAccessToken()).getSubject(), GrpcStatus.UNAUTHENTICATED);
    assertThat(connection.asSubject(secondTokens.getAccessToken()).getSubject().await(TIMEOUT).getAccount()).isEqualTo(
        "anne");
    anne.sessions().end().await(TIMEOUT);
    assertThat(anne.sessions().list().await(TIMEOUT)).isEmpty();
    assertThat(anne.disable().await(TIMEOUT).getDisabled()).isTrue();
    assertThat(catchThrowable(() -> signIn("anne"))).isNotNull();
    assertThat(anne.enable().await(TIMEOUT).getDisabled()).isFalse();
    assertThat(signIn("anne").getSession()).isNotEmpty();
  }

  @Test
  void asksForANewPassword() throws TimeoutException {
    users.record("anne").setPassword("battery staple").await(TIMEOUT);
    users.record("anne").requireNewPassword().await(TIMEOUT);
    Flow flow = authentication.flows().start("sign-in").compose(newFlow -> newFlow.password("anne", "battery staple")).await(
        TIMEOUT);

    assertThat(flow.getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
    assertThat(flow.getTokens()).isNull();
    assertThat(authentication.flow(flow.getId()).get().await(TIMEOUT).getStatus()).isEqualTo(Status.NEEDS_NEW_PASSWORD);
    Flow complete = flow.newPassword(PASSWORD).await(TIMEOUT);

    assertThat(complete.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(complete.getTokens().getAccessToken()).isNotEmpty();
    assertThat(complete.getRedirectUrl()).isEmpty();
    assertThat(signIn("anne").getSession()).isNotEmpty();
  }

  @Test
  void refusesAWrongPasswordAsAnUnknownName() throws TimeoutException {
    Flow flow = authentication.flows().start("sign-in").await(TIMEOUT);

    Throwable wrongPasswordFailure = catchThrowable(() -> flow.password("anne", "wrong horse").await(TIMEOUT));
    Throwable unknownAccountFailure = catchThrowable(() -> flow.password("nobody", "wrong horse").await(TIMEOUT));

    assertFails(flow.password("anne", "wrong horse"), GrpcStatus.PERMISSION_DENIED);
    assertThat(wrongPasswordFailure).hasMessage(unknownAccountFailure.getMessage());
    assertThat(flow.password("anne", PASSWORD).await(TIMEOUT).getStatus()).isEqualTo(Status.COMPLETE);
    assertFails(authentication.flow("nothing").get(), GrpcStatus.NOT_FOUND);
    assertFails(authentication.flows().start("nothing"), GrpcStatus.NOT_FOUND, "'nothing'");
  }

  @Test
  void addsFactorsAndTakesThemAway() throws TimeoutException {
    Tokens tokens = signIn("anne");
    Flow codes = authentication.flows().start("add-recovery-codes", tokens.getAccessToken()).await(TIMEOUT);
    Flow totp = authentication.flows().start("add-totp", tokens.getAccessToken()).await(TIMEOUT);

    assertThat(codes.getStatus()).isEqualTo(Status.COMPLETE);
    assertThat(codes.getRecoveryCodes()).isNotEmpty();
    assertThat(totp.getStatus()).isEqualTo(Status.NEEDS_NEW_FACTOR);
    assertThat(totp.getChallenges().getFirst().getTotpUri()).startsWith("otpauth://");
    assertFails(authentication.flow(totp.getId()).get(), GrpcStatus.UNAUTHENTICATED);
    assertThat(authentication.flow(totp.getId()).get(tokens.getAccessToken()).await(TIMEOUT).getStatus()).isEqualTo(
        Status.NEEDS_NEW_FACTOR);
    Map<Method, String> factors = users.record("anne").factors().list().await(TIMEOUT).stream().collect(Collectors
        .toMap(Factor::getMethod, Factor::getId));
    FactorReference recovery = users.record("anne").factor(factors.get(Method.METHOD_RECOVERY_CODE));
    assertThat(recovery.delete().await(TIMEOUT)).isTrue();
    assertThat(recovery.delete().await(TIMEOUT)).isFalse();
    assertFails(users.record("anne").factor(factors.get(Method.METHOD_PASSWORD)).delete(),
        GrpcStatus.FAILED_PRECONDITION, "last");
  }

  @Test
  void recoversAPasswordWithACodeThatTheApplicationSends() throws TimeoutException {
    users.record("anne").update().set("email", "anne@example.com").save().await(TIMEOUT);

    Flow waitingFlow = authentication.flows().start("recover-password").compose(flow -> flow.sendCode("anne@example.com"))
        .await(
            TIMEOUT);
    assertThat(waitingFlow.getDeliveries().getFirst().getRecipient()).isEqualTo("anne@example.com");
    waitingFlow.code(waitingFlow.getDeliveries().getFirst().getCode()).compose(flow -> flow.newPassword("battery staple"))
        .await(
            TIMEOUT);

    assertThat(authentication.flows().start("sign-in").compose(flow -> flow.password("anne@example.com", "battery staple"))
        .await(TIMEOUT).getStatus()).isEqualTo(Status.COMPLETE);
  }

  @Test
  void showsWhereAnAccountIsSignedIn() throws TimeoutException {
    Device laptop = Device.newBuilder().setAddress("192.0.2.1").setUserAgent("Firefox").build();
    Device phone = Device.newBuilder().setAddress("192.0.2.2").setUserAgent("Chrome").build();
    AccountReference<User> anne = users.record("anne");
    Tokens tokens = authentication.flows().start("sign-in").compose(flow -> flow.withDevice(laptop).identify("anne"))
        .compose(flow -> flow.password(PASSWORD)).map(Flow::getTokens).await(TIMEOUT);
    Session firstSession = anne.sessions().list().await(TIMEOUT).getFirst();

    assertThat(firstSession.getDevice()).isEqualTo(laptop);
    Tokens nextTokens = authentication.refresh(tokens.getRefreshToken(), phone).await(TIMEOUT);
    assertThat(anne.sessions().list().await(TIMEOUT)).singleElement().satisfies(session -> {
      assertThat(session.getDevice()).isEqualTo(phone);
      assertThat(session.getLastSeenTime()).isNotEqualTo(firstSession.getLastSeenTime());
    });
    authentication.refresh(nextTokens.getRefreshToken()).await(TIMEOUT);

    assertThat(anne.sessions().list().await(TIMEOUT)).extracting(Session::getDevice).containsExactly(phone);
  }

  @Test
  void refreshesASessionAndSignsOut() throws TimeoutException {
    Tokens firstTokens = signIn("anne");

    Tokens secondTokens = authentication.refresh(firstTokens.getRefreshToken()).await(TIMEOUT);

    assertThat(secondTokens.getSession()).isEqualTo(firstTokens.getSession());
    assertThat(connection.asSubject(secondTokens.getAccessToken()).getSubject().await(TIMEOUT).getSession())
        .isEqualTo(firstTokens
            .getSession());
    authentication.signOut(secondTokens.getAccessToken()).await(TIMEOUT);
    assertFails(authentication.refresh(secondTokens.getRefreshToken()), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void passesATransactionTokenOn() throws TimeoutException {
    Tokens tokens = signIn("anne");
    projects.record("ledger").access().binding("editor", "anne").create().await(TIMEOUT);
    TransactionContext context = TransactionContext.newBuilder().setTransaction("t-1").setScope("/alarms").setClaims(
        Struct.newBuilder().putFields("name", Value.newBuilder().setStringValue("Anne").build())).build();

    TransactionToken token = authentication.issueTransactionToken(tokens.getAccessToken(), context).await(TIMEOUT);
    Backend anne = connection.asSubject(token.getToken());
    TransactionToken renewedToken = authentication.renewTransactionToken(token.getToken()).await(TIMEOUT);

    assertThat(anne.getSubject().await(TIMEOUT)).satisfies(subject -> {
      assertThat(subject.getAccount()).isEqualTo("anne");
      assertThat(subject.getTransaction()).isEqualTo("t-1");
      assertThat(subject.getClaims().getFieldsOrThrow("name").getStringValue()).isEqualTo("Anne");
    });
    assertThat(anne.collection(Project.getDefaultInstance()).query().count().await(TIMEOUT)).isEqualTo(1);
    assertThat(connection.asSubject(renewedToken.getToken()).getSubject().await(TIMEOUT).getTransaction()).isEqualTo("t-1");
    assertThat(authentication.issueServiceToken().await(TIMEOUT).getToken()).isNotEmpty();
    assertFails(connection.asSubject(token.getToken() + "x").getSubject(), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void setsTheSubjectOnlyForAPerson() throws TimeoutException {
    createRole("owner", "secrets.create", "secrets.get");
    projects.record("ledger").access().binding("owner", "anne").create().await(TIMEOUT);
    Secret secretRecord = Secret.newBuilder().setProjectId("ledger").setCiphertext(ByteString.copyFromUtf8("x")).build();

    Secret createdSecret = signInAsAnne().collection(Secret.getDefaultInstance()).create(secretRecord).string("created_by")
        .setSubject().save().await(TIMEOUT);

    assertThat(createdSecret.getCreatedBy()).isEqualTo("anne");
    assertFails(backend.collection(Secret.getDefaultInstance()).create(secretRecord)
        .string("created_by").setSubject().save(), GrpcStatus.FAILED_PRECONDITION);
  }

  @Test
  void givesAClientApplicationANewSecret() throws TimeoutException {
    backend.clientApplications().create(ClientApplication.newBuilder().setId("grafana").setDisplayName("Grafana")
        .addRedirectUrls("https://grafana.example.com/login").addScopes("openid").build()).save().await(TIMEOUT);

    String firstSecret = backend.clientApplication("grafana").renewSecret().await(TIMEOUT);
    String secondSecret = backend.clientApplication("grafana").renewSecret().await(TIMEOUT);

    assertThat(firstSecret).isNotEmpty().isNotEqualTo(secondSecret);
    assertThat(backend.clientApplication("grafana").get().await(TIMEOUT).getDisplayName()).isEqualTo("Grafana");
    assertFails(backend.clientApplication("nobody").renewSecret(), GrpcStatus.NOT_FOUND);
  }

  @Test
  void letsAnyServiceManageAccountsAndRolesAsItself() throws TimeoutException {
    ServiceBackend other = client.connect("console").await(TIMEOUT).asService();
    User admin = User.newBuilder().setId("admin").setUsername("admin").build();
    for (int start = 0; start < 2; start++) {
      other.role("administrator").setPermissions("users.update")
          .compose(_ -> other.accounts(User.getDefaultInstance()).createIfAbsent(admin, PASSWORD).save())
          .compose(_ -> other.access().binding("administrator", "admin").create())
          .await(TIMEOUT);
    }
    other.accounts(User.getDefaultInstance()).record("anne").setPassword("another horse").await(TIMEOUT);

    Backend adminBackend = connection.asSubject(signIn("admin").getAccessToken());
    assertThat(adminBackend.access().hasPermission("users.update").await(TIMEOUT)).isTrue();
    assertThat(other.collection(Project.getDefaultInstance()).query().count().await(TIMEOUT)).isEqualTo(1);
    assertThat(other.access().bindings().list().await(TIMEOUT)).hasSize(1);
  }

  @Test
  void changesAndDeletesARole() throws TimeoutException {
    RoleReference viewer = backend.role("viewer");

    assertThat(viewer.getId()).isEqualTo("viewer");
    assertFails(viewer.get(), GrpcStatus.NOT_FOUND, "'viewer'");
    assertThat(viewer.delete().await(TIMEOUT)).isFalse();
    viewer.setPermissions("projects.get", "alarms.get", "projects.get").await(TIMEOUT);
    assertThat(viewer.get().await(TIMEOUT).getPermissionsList()).containsExactly("projects.get", "alarms.get");
    viewer.setPermissions("projects.get").await(TIMEOUT);
    assertThat(viewer.get().await(TIMEOUT).getPermissionsList()).containsExactly("projects.get");
    assertThat(backend.roles().list().await(TIMEOUT)).extracting(Role::getId).containsExactly("editor", "viewer");
    assertFails(viewer.setPermissions("projects.steal"), GrpcStatus.INVALID_ARGUMENT, "'projects.steal'");
    projects.record("ledger").access().binding("viewer", "anne").create().await(TIMEOUT);
    assertFails(viewer.delete(), GrpcStatus.FAILED_PRECONDITION, "'anne'");
    projects.record("ledger").access().binding("viewer", "anne").delete().await(TIMEOUT);
    assertThat(viewer.delete().await(TIMEOUT)).isTrue();
  }

  @Test
  void listsTheBindingsOfARecordARoleAndAnAccount() throws TimeoutException {
    createAccount("bob");
    createRole("viewer", "projects.get");
    Access ledger = projects.record("ledger").access();
    ledger.binding("editor", "anne").create().await(TIMEOUT);
    ledger.binding("viewer", "bob").create().await(TIMEOUT);
    backend.access().binding("viewer", "anne").create().await(TIMEOUT);

    assertThat(ledger.bindings().list().await(TIMEOUT)).extracting(Binding::getRole, Binding::getAccount)
        .containsExactlyInAnyOrder(tuple("editor", "anne"), tuple("viewer", "bob"));
    assertThat(backend.role("viewer").bindings().list().await(TIMEOUT)).extracting(Binding::getAccount,
        Binding::getResourceId).containsExactlyInAnyOrder(tuple("bob", "ledger"), tuple("anne", ""));
    assertThat(users.record("anne").bindings().list().await(TIMEOUT)).extracting(Binding::getRole, Binding::getResourceId)
        .containsExactlyInAnyOrder(tuple("editor", "ledger"), tuple("viewer", ""));
    assertThat(ledger.bindings().list().await(TIMEOUT)).allSatisfy(binding -> assertThat(binding.hasCreateTime())
        .isTrue());
    assertFails(ledger.binding("missing", "anne").create(), GrpcStatus.FAILED_PRECONDITION, "'missing'");
  }

  @Test
  void refusesAPasskeyThatIsNone() throws TimeoutException {
    Flow flow = authentication.flows().start("sign-in").compose(newFlow -> newFlow.identify("anne")).await(TIMEOUT);

    assertThat(catchThrowable(() -> flow.passkey(new JsonObject()).await(TIMEOUT))).isNotNull();
    assertThat(catchThrowable(() -> flow.totp("000000").await(TIMEOUT))).isNotNull();
    assertThat(catchThrowable(() -> flow.recoveryCode("x").await(TIMEOUT))).isNotNull();
    assertThat(catchThrowable(() -> flow.provider("acme", "c", "s").await(TIMEOUT))).isNotNull();
  }
}
