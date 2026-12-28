package dev.cloudeko.backend.tests.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.FieldTransform;
import dev.cloudeko.backend.api.v1.Role;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.permission.internal.BindingService;
import dev.cloudeko.backend.permission.internal.RoleService;
import dev.cloudeko.backend.storage.v1.EventEntity;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public abstract class RecordAccessDatabaseTest extends RecordDatabaseTest {

  private io.vertx.ext.auth.User anne;

  @BeforeEach
  void createAnne() throws TimeoutException {
    createProject("ledger");
    createProject("garden");
    write(ALARM_SERVICE, create(NEW_ALARM), create(NEW_ALARM.toBuilder().setId("a2").setProjectId("garden").build()));
    createRole("operator", "projects.get", "alarms.get", "alarms.update");
    anne = createAccount("anne");
  }

  @Test
  void showsNothingToAnAccountWithoutARole() throws TimeoutException {
    assertThat(listProjects(anne)).isEmpty();
    assertThat(listAlarms(anne, "")).isEmpty();
    assertThat(listAlarms(anne, "project_id = \"ledger\"")).isEmpty();
    assertFailure(catchThrowable(() -> records.get(anne, getTypeName(NEW_ALARM), "a1").await(TIMEOUT)),
        GrpcStatus.PERMISSION_DENIED, "'anne'", "'alarms.get'");
    assertFailure(failWrite(anne, update(NEW_ALARM, "signal")), GrpcStatus.PERMISSION_DENIED, "'alarms.update'");
  }

  @Test
  void showsTheRecordsOfTheProjectsOfAnAccount() throws TimeoutException {
    createBinding("operator", "anne", "ledger");

    assertThat(listProjects(anne)).containsExactly("ledger");
    assertThat(listAlarms(anne, "")).containsExactly("a1");
    assertThat(listAlarms(anne, "project_id = \"ledger\"")).containsExactly("a1");
    assertThat(listAlarms(anne, "project_id = \"garden\"")).isEmpty();
    assertThat(listAlarms(anne, "project_id = \"ledger\" OR project_id = \"garden\"")).containsExactly("a1");
  }

  @Test
  void showsEverythingToARoleOnTheInstallation() throws TimeoutException {
    createBinding("operator", "anne", "");

    assertThat(listProjects(anne)).containsExactly("garden", "ledger");
    assertThat(listAlarms(anne, "")).containsExactly("a1", "a2");
  }

  @Test
  void writesOnlyWhereTheRoleHolds() throws TimeoutException {
    createBinding("operator", "anne", "ledger");
    FieldTransform subject = FieldTransform.newBuilder().setField("acknowledged_by").setSubject(Empty
        .getDefaultInstance()).build();

    Alarm acknowledgedAlarm = writeAlarm(anne, transform(NEW_ALARM, subject));
    Throwable otherProjectFailure = failWrite(anne, transform(NEW_ALARM.toBuilder().setId("a2").build(), subject));
    Throwable moveFailure = failWrite(anne, update(NEW_ALARM.toBuilder().setProjectId("garden").build(), "project_id"));

    assertThat(acknowledgedAlarm.getAcknowledgedBy()).isEqualTo("anne");
    assertFailure(otherProjectFailure, GrpcStatus.PERMISSION_DENIED);
    assertFailure(moveFailure, GrpcStatus.PERMISSION_DENIED);
    assertThat(getAlarm("a1").getProjectId()).isEqualTo("ledger");
  }

  @Test
  void writesByFilterOnlyWhereTheRoleHolds() throws TimeoutException {
    createBinding("operator", "anne", "ledger");

    long count = write(anne, updateMatching(Alarm.newBuilder().setAcknowledgedBy("anne").build(), "",
        "acknowledged_by")).getFirst().getCount();

    assertThat(count).isEqualTo(1);
    assertThat(getAlarm("a2").getAcknowledgedBy()).isEmpty();
  }

  @Test
  void refusesWhatACollectionHasNoPermissionFor() throws TimeoutException {
    createBinding("operator", "anne", "");

    assertFailure(failWrite(anne, create(NEW_ALARM.toBuilder().setId("a3").setSignal("s").build())),
        GrpcStatus.PERMISSION_DENIED, "'CREATE'");
    assertFailure(failWrite(anne, delete(NEW_ALARM, "a1", "")), GrpcStatus.PERMISSION_DENIED, "'DELETE'");
  }

  @Test
  void createsUnderAResourceThatTheSameBatchCreates() throws TimeoutException {
    createRole("owner", "projects.create", "projects.get", "alarms.update");
    createBinding("owner", "anne", "");

    write(anne, create(Project.newBuilder().setId("yard").setState(Project.State.ACTIVE).build()));

    assertThat(listProjects(anne)).containsExactly("garden", "ledger", "yard");
  }

  @Test
  void takesARoleAwayAtOnce() throws TimeoutException {
    createBinding("operator", "anne", "ledger");
    assertThat(listAlarms(anne, "")).isNotEmpty();

    deleteBinding("operator", "anne", "ledger");

    assertThat(listAlarms(anne, "")).isEmpty();
  }

  @Test
  void followsAChangeOfTheRole() throws TimeoutException {
    createBinding("operator", "anne", "ledger");

    createRole("operator", "projects.get");

    assertThat(listProjects(anne)).containsExactly("ledger");
    assertThat(listAlarms(anne, "")).isEmpty();
  }

  @Test
  void deletesTheBindingsOfADeletedResource() throws TimeoutException {
    createBinding("operator", "anne", "ledger");
    write(ALARM_SERVICE, delete(Project.getDefaultInstance(), "ledger", ""));

    assertThat(listBindings("anne")).isEmpty();
    createProject("ledger");
    assertThat(listProjects(anne)).isEmpty();
  }

  @Test
  void givesANewResourceNothingThatAnEarlierOneLeftBehind() throws TimeoutException {
    iam.getBindingClient().create(binding("operator", "anne", "yard")).await(TIMEOUT);

    assertThat(listProjects(anne)).isEmpty();
    createProject("yard");
    assertThat(listBindings("anne")).isEmpty();
    assertThat(listProjects(anne)).isEmpty();
  }

  @Test
  void refusesToReplaceAResourceInOneBatch() throws TimeoutException {
    createBinding("operator", "anne", "ledger");
    Write creation = create(Project.newBuilder().setId("ledger").setState(Project.State.ACTIVE).build());

    Throwable failure = failWrite(ALARM_SERVICE, delete(Project.getDefaultInstance(), "ledger", ""), creation);

    assertFailure(failure, GrpcStatus.INVALID_ARGUMENT, "'ledger'", "same batch");
    assertThat(listProjects(anne)).containsExactly("ledger");
    assertThat(listBindings("anne")).hasSize(1);
  }

  @Test
  void letsNobodyGiveMoreThanTheyHave() throws TimeoutException {
    createRole("manager", "roles.update", "roles.get", "bindings.create", "projects.get");
    createAccount("bob");
    createBinding("manager", "anne", "");
    setRole(anne, "visitor", "projects.get");
    createBinding(anne, binding("visitor", "bob", "ledger"));

    assertThat(listProjects(createSubject("bob"))).containsExactly("ledger");
    assertFailure(catchThrowable(() -> setRole(anne, "spy", "alarms.get")), GrpcStatus.PERMISSION_DENIED,
        "'alarms.get'");
    assertFailure(catchThrowable(() -> setRole(anne, "visitor", "projects.get", "alarms.get")),
        GrpcStatus.PERMISSION_DENIED, "'alarms.get'");
    assertFailure(catchThrowable(() -> createBinding(anne, binding("operator", "anne", "ledger"))),
        GrpcStatus.PERMISSION_DENIED);
    assertThat(backend.roles.get(anne, "visitor").await(TIMEOUT).getPermissionsList()).containsExactly("projects.get");
  }

  @Test
  void letsAnAccountTakePermissionsOutOfARoleThatHasMoreThanItself() throws TimeoutException {
    createRole("manager", "roles.update");
    createBinding("manager", "anne", "");

    setRole(anne, "operator", "alarms.get");

    assertThat(backend.roles.get(ALARM_SERVICE, "operator").await(TIMEOUT).getPermissionsList()).containsExactly(
        "alarms.get");
  }

  @Test
  void letsAManagerOfOneProjectBindThere() throws TimeoutException {
    createRole("project-manager", "bindings.create", "bindings.delete", "bindings.get", "projects.get", "alarms.get",
        "alarms.update");
    createAccount("bob");
    createBinding("project-manager", "anne", "ledger");
    createBinding(anne, binding("operator", "bob", "ledger"));
    BindingService bindings = backend.bindings;
    ResourceName ledger = new ResourceName(getTypeName(Project.getDefaultInstance()), "ledger");

    assertThat(listAlarms(createSubject("bob"), "")).containsExactly("a1");
    assertThat(bindings.listByResource(anne, ledger).await(TIMEOUT)).extracting(Binding::getAccount)
        .containsExactlyInAnyOrder("anne", "bob");
    assertFailure(catchThrowable(() -> createBinding(anne, binding("operator", "bob", "garden"))),
        GrpcStatus.PERMISSION_DENIED);
    assertFailure(catchThrowable(() -> createBinding(anne, binding("operator", "bob", ""))), GrpcStatus.PERMISSION_DENIED);
    assertFailure(catchThrowable(() -> bindings.listByAccount(anne, "bob").await(TIMEOUT)),
        GrpcStatus.PERMISSION_DENIED);
    assertFailure(catchThrowable(() -> bindings.listByRole(anne, "operator").await(TIMEOUT)),
        GrpcStatus.PERMISSION_DENIED);
    assertFailure(catchThrowable(() -> bindings.listByResource(createSubject("bob"), ledger).await(TIMEOUT)),
        GrpcStatus.PERMISSION_DENIED);
    assertFailure(catchThrowable(() -> bindings.delete(createSubject("bob"), binding("operator", "bob", "ledger")).await(
        TIMEOUT)), GrpcStatus.PERMISSION_DENIED);
    bindings.delete(anne, binding("operator", "bob", "ledger")).await(TIMEOUT);
    assertThat(listAlarms(createSubject("bob"), "")).isEmpty();
  }

  @Test
  void needsAPermissionForTheRoles() throws TimeoutException {
    RoleService roles = backend.roles;

    assertFailure(catchThrowable(() -> roles.list(anne).await(TIMEOUT)), GrpcStatus.PERMISSION_DENIED, "'roles.get'");
    assertFailure(catchThrowable(() -> roles.get(anne, "operator").await(TIMEOUT)), GrpcStatus.PERMISSION_DENIED);
    assertFailure(catchThrowable(() -> setRole(anne, "operator")), GrpcStatus.PERMISSION_DENIED, "'roles.update'");
    assertFailure(catchThrowable(() -> roles.delete(anne, "operator").await(TIMEOUT)), GrpcStatus.PERMISSION_DENIED,
        "'roles.delete'");
    createRole("reader", "roles.get");
    createBinding("reader", "anne", "");
    assertThat(roles.list(anne).await(TIMEOUT)).extracting(Role::getId).containsExactly("operator", "reader");
  }

  @Test
  void refusesBindingsAndRolesThatNameNothing() {
    Binding alarmBinding = binding("operator", "anne", "a1").toBuilder().setResourceType(getTypeName(NEW_ALARM)).build();
    Binding incompleteBinding = binding("operator", "anne", "ledger").toBuilder().clearResourceId().build();

    assertFailure(failBind(binding("operator", "nobody", "ledger")), GrpcStatus.FAILED_PRECONDITION, "'nobody'");
    assertFailure(failBind(binding("missing", "anne", "ledger")), GrpcStatus.FAILED_PRECONDITION, "'missing'");
    assertFailure(failBind(binding("operator", "anne", "missing")), GrpcStatus.FAILED_PRECONDITION, "'missing'");
    assertFailure(failBind(alarmBinding), GrpcStatus.INVALID_ARGUMENT, "'resource_type'");
    assertFailure(failBind(incompleteBinding), GrpcStatus.INVALID_ARGUMENT, "'resource_id'");
    assertFailure(failBind(binding("", "anne", "ledger")), GrpcStatus.INVALID_ARGUMENT, "'role'");
    assertFailure(failBind(binding("operator", "", "ledger")), GrpcStatus.INVALID_ARGUMENT, "'account'");
    assertFailure(catchThrowable(() -> createRole("r", "made.up")), GrpcStatus.INVALID_ARGUMENT, "'made.up'");
    assertFailure(catchThrowable(() -> createRole("a role")), GrpcStatus.INVALID_ARGUMENT, "'id'");
    assertFailure(catchThrowable(() -> createRole("r", IntStream.range(0, 501).mapToObj(i -> "p" + i).toArray(
        String[]::new))), GrpcStatus.INVALID_ARGUMENT, "500");
  }

  private Throwable failBind(Binding binding) {
    return catchThrowable(() -> createBinding(ALARM_SERVICE, binding));
  }

  @Test
  void hasNothingUnderNamesThatDoNotExist() throws TimeoutException {
    assertFailure(catchThrowable(() -> backend.roles.get(ALARM_SERVICE, "missing").await(TIMEOUT)), GrpcStatus.NOT_FOUND,
        "'missing'");
    assertFailure(catchThrowable(() -> backend.roles.delete(ALARM_SERVICE, "missing").await(TIMEOUT)),
        GrpcStatus.NOT_FOUND);
    assertFailure(catchThrowable(() -> deleteBinding("operator", "anne", "ledger")), GrpcStatus.NOT_FOUND, "'operator'",
        "'anne'");
    assertThat(backend.bindings.listByRole(ALARM_SERVICE, "missing").await(TIMEOUT)).isEmpty();
    assertThat(backend.bindings.listByResource(ALARM_SERVICE, new ResourceName("missing", "")).await(TIMEOUT)).isEmpty();
  }

  @Test
  void ignoresABindingThatExistsAlready() throws TimeoutException {
    createBinding("operator", "anne", "ledger");
    createBinding("operator", "anne", "ledger");

    assertThat(listBindings("anne")).singleElement().satisfies(binding -> assertThat(binding.hasCreateTime()).isTrue());
  }

  @Test
  void keepsARoleThatIsInUse() throws TimeoutException {
    createBinding("operator", "anne", "ledger");

    assertFailure(catchThrowable(() -> backend.roles.delete(ALARM_SERVICE, "operator").await(TIMEOUT)),
        GrpcStatus.FAILED_PRECONDITION, "'anne'", "'operator'");
    deleteBinding("operator", "anne", "ledger");
    backend.roles.delete(ALARM_SERVICE, "operator").await(TIMEOUT);

    assertThat(backend.roles.list(ALARM_SERVICE).await(TIMEOUT)).isEmpty();
  }

  @Test
  void deletesAnAccountWithItsBindings() throws TimeoutException {
    createBinding("operator", "anne", "ledger");
    write(ALARM_SERVICE, delete(User.getDefaultInstance(), "anne", ""));

    assertThat(listBindings("anne")).isEmpty();
    createAccount("anne");
    assertThat(listProjects(anne)).isEmpty();
  }

  @Test
  void namesTheAccountOfAWriteInItsEvents() throws TimeoutException {
    createBinding("operator", "anne", "ledger");

    write(anne, update(NEW_ALARM.toBuilder().setSignal("s").build(), "signal"));

    List<EventEntity> events = database.table(EventEntity.getDefaultInstance()).list(database.table(EventEntity
        .getDefaultInstance()).query().orderBy("sequence")).await(TIMEOUT);
    assertThat(events).last().satisfies(event -> {
      assertThat(event.getAccount()).isEqualTo("anne");
      assertThat(event.getTransactionId()).isEqualTo("transaction");
    });
  }
}
