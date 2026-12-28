package dev.cloudeko.backend.tests.access;

import static dev.cloudeko.backend.access.internal.ResourceName.INSTALLATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.backend.access.internal.BindingClient;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.api.v1.Binding;
import dev.cloudeko.backend.api.v1.Role;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class AccessDatabaseTest extends IamDatabaseTest {

  private static final ResourceName PLANT = new ResourceName("plants", "north");
  private static final ResourceName LEDGER = new ResourceName("projects", "ledger");
  private static final ResourceName ARCHIVE = new ResourceName("projects", "archive");

  private void setRole(String id, String... permissions) throws TimeoutException {
    iam.getRoleClient().set(role(id, permissions)).await(TIMEOUT);
  }

  private Role role(String id, String... permissions) {
    return Role.newBuilder().setId(id).addAllPermissions(List.of(permissions)).build();
  }

  private Binding binding(String role, String account, ResourceName resource) {
    return Binding.newBuilder().setRole(role).setAccount(account).setResourceType(resource.collection()).setResourceId(
        resource.id()).build();
  }

  private void createBinding(String role, String account, ResourceName resource) throws TimeoutException {
    iam.getBindingClient().create(binding(role, account, resource)).await(TIMEOUT);
  }

  private boolean isAllowed(String account, String permission, ResourceName... path) throws TimeoutException {
    return iam.getAccessClient().isAllowed(account, permission, List.of(path)).await(TIMEOUT);
  }

  private List<Binding> withoutTimes(List<Binding> bindings) {
    return bindings.stream().map(binding -> binding.toBuilder().clearCreateTime().build()).toList();
  }

  @Test
  void givesThePermissionsOfARoleOnItsResourceOnly() throws TimeoutException {
    setRole("viewer", "projects.get", "alarms.get");
    createBinding("viewer", "anne", LEDGER);

    assertThat(isAllowed("anne", "alarms.get", LEDGER, INSTALLATION)).isTrue();
    assertThat(isAllowed("anne", "alarms.update", LEDGER, INSTALLATION)).isFalse();
    assertThat(isAllowed("anne", "alarms.get", ARCHIVE, INSTALLATION)).isFalse();
    assertThat(isAllowed("anne", "alarms.get", INSTALLATION)).isFalse();
    assertThat(isAllowed("bob", "alarms.get", LEDGER, INSTALLATION)).isFalse();
  }

  @Test
  void givesThePermissionsOfARoleUnderItsResource() throws TimeoutException {
    setRole("viewer", "alarms.get");
    createBinding("viewer", "anne", PLANT);
    createBinding("viewer", "bob", INSTALLATION);

    assertThat(isAllowed("anne", "alarms.get", LEDGER, PLANT, INSTALLATION)).isTrue();
    assertThat(isAllowed("anne", "alarms.get", LEDGER, INSTALLATION)).isFalse();
    assertThat(isAllowed("bob", "alarms.get", LEDGER, PLANT, INSTALLATION)).isTrue();
  }

  @Test
  void listsTheResourcesOnWhichARoleIsGranted() throws TimeoutException {
    setRole("viewer", "alarms.get");
    createBinding("viewer", "anne", LEDGER);
    createBinding("viewer", "anne", PLANT);
    createBinding("viewer", "bob", INSTALLATION);

    assertThat(iam.getAccessClient().listResources("anne", "alarms.get").await(TIMEOUT)).containsExactlyInAnyOrder(LEDGER,
        PLANT);
    assertThat(iam.getAccessClient().listResources("anne", "alarms.update").await(TIMEOUT)).isEmpty();
    assertThat(iam.getAccessClient().listResources("bob", "alarms.get").await(TIMEOUT)).containsExactly(INSTALLATION);
  }

  @Test
  void replacesThePermissionsOfARoleEachTime() throws TimeoutException {
    createBinding("viewer", "anne", LEDGER);
    for (String permission : List.of("alarms.get", "alarms.update", "alarms.delete")) {
      setRole("viewer", permission);

      assertThat(iam.getRoleClient().find("viewer").await(TIMEOUT)).contains(role("viewer", permission));
      assertThat(isAllowed("anne", permission, LEDGER, INSTALLATION)).isTrue();
      assertThat(isAllowed("anne", "projects.get", LEDGER, INSTALLATION)).isFalse();
    }
    assertThat(isAllowed("anne", "alarms.get", LEDGER, INSTALLATION)).isFalse();
    assertThat(isAllowed("anne", "alarms.update", LEDGER, INSTALLATION)).isFalse();
    assertThat(iam.getRoleClient().list().await(TIMEOUT)).hasSize(1);
  }

  @Test
  void keepsARoleWithManyPermissions() throws TimeoutException {
    String[] permissions = IntStream.range(0, 500).mapToObj(i -> "collection-" + i + ".update").toArray(String[]::new);
    setRole("everything", permissions);
    createBinding("everything", "anne", LEDGER);

    assertThat(iam.getRoleClient().find("everything").await(TIMEOUT)).contains(role("everything", permissions));
    assertThat(isAllowed("anne", "collection-499.update", LEDGER, INSTALLATION)).isTrue();
    assertThat(isAllowed("anne", "collection-500.update", LEDGER, INSTALLATION)).isFalse();
  }

  @Test
  void allowsNothingWithARoleWithoutPermissions() throws TimeoutException {
    setRole("viewer");
    createBinding("viewer", "anne", LEDGER);

    assertThat(iam.getRoleClient().find("viewer").await(TIMEOUT)).contains(role("viewer"));
    assertThat(isAllowed("anne", "alarms.get", LEDGER, INSTALLATION)).isFalse();
  }

  @Test
  void listsTheRolesInTheOrderOfTheirIds() throws TimeoutException {
    setRole("viewer", "alarms.get");
    setRole("editor", "alarms.update");

    assertThat(iam.getRoleClient().list().await(TIMEOUT)).containsExactly(role("editor", "alarms.update"), role("viewer",
        "alarms.get"));
  }

  @Test
  void deletesARole() throws TimeoutException {
    setRole("viewer", "alarms.get");
    createBinding("viewer", "anne", LEDGER);
    iam.getRoleClient().delete("viewer").await(TIMEOUT);

    assertThat(iam.getRoleClient().find("viewer").await(TIMEOUT)).isEmpty();
    assertThat(isAllowed("anne", "alarms.get", LEDGER, INSTALLATION)).isFalse();
    iam.getRoleClient().delete("viewer").await(TIMEOUT);
  }

  @ParameterizedTest
  @ValueSource(strings = { "", "*", "shift supervisor", "a:b", "a#b", "a/b" })
  void rejectsARoleWithAnInvalidId(String id) throws TimeoutException {
    assertThatThrownBy(() -> setRole(id, "alarms.get")).isInstanceOfSatisfying(StatusException.class,
        failure -> assertThat(failure.status()).isEqualTo(GrpcStatus.INVALID_ARGUMENT));
    assertThat(iam.getRoleClient().find(id).await(TIMEOUT)).isEmpty();
    assertThat(iam.getBindingClient().listByRole(id).await(TIMEOUT)).isEmpty();
  }

  @Test
  void listsTheBindingsFromEachSide() throws TimeoutException {
    createBinding("viewer", "anne", LEDGER);
    createBinding("viewer", "anne", INSTALLATION);
    createBinding("editor", "anne", LEDGER);
    createBinding("viewer", "bob", ARCHIVE);

    BindingClient bindings = iam.getBindingClient();
    assertThat(withoutTimes(bindings.listByResource(LEDGER).await(TIMEOUT))).containsExactlyInAnyOrder(binding("viewer",
        "anne", LEDGER), binding("editor", "anne", LEDGER));
    assertThat(withoutTimes(bindings.listByResource(INSTALLATION).await(TIMEOUT))).containsExactly(binding("viewer",
        "anne", INSTALLATION));
    assertThat(withoutTimes(bindings.listByRole("viewer").await(TIMEOUT))).containsExactlyInAnyOrder(binding("viewer",
        "anne", LEDGER), binding("viewer", "anne", INSTALLATION), binding("viewer", "bob", ARCHIVE));
    assertThat(withoutTimes(bindings.listByAccount("anne").await(TIMEOUT))).containsExactlyInAnyOrder(binding("viewer",
        "anne", LEDGER), binding("viewer", "anne", INSTALLATION), binding("editor", "anne", LEDGER));
    assertThat(bindings.listByCollection("projects").await(TIMEOUT)).hasSize(3);
    assertThat(bindings.listByCollection("project").await(TIMEOUT)).isEmpty();
    assertThat(bindings.listByAccount("carol").await(TIMEOUT)).isEmpty();
  }

  @Test
  void keepsTheTimeOfABindingThatIsCreatedTwice() throws TimeoutException {
    createBinding("viewer", "anne", LEDGER);
    Binding firstBinding = iam.getBindingClient().find(LEDGER, "viewer", "anne").await(TIMEOUT).orElseThrow();
    createBinding("viewer", "anne", LEDGER);

    assertThat(firstBinding.getCreateTime().getSeconds()).isPositive();
    assertThat(iam.getBindingClient().listByResource(LEDGER).await(TIMEOUT)).containsExactly(firstBinding);
  }

  @Test
  void deletesOneBindingAndKeepsTheOthersOfTheSameRole() throws TimeoutException {
    setRole("viewer", "alarms.get");
    createBinding("viewer", "anne", LEDGER);
    createBinding("viewer", "anne", ARCHIVE);
    iam.getBindingClient().delete(List.of(binding("viewer", "anne", LEDGER))).await(TIMEOUT);

    assertThat(isAllowed("anne", "alarms.get", LEDGER, INSTALLATION)).isFalse();
    assertThat(isAllowed("anne", "alarms.get", ARCHIVE, INSTALLATION)).isTrue();
    iam.getBindingClient().delete(List.of(binding("viewer", "anne", ARCHIVE))).await(TIMEOUT);
    assertThat(isAllowed("anne", "alarms.get", ARCHIVE, INSTALLATION)).isFalse();
    assertThat(iam.getBindingClient().listByAccount("anne").await(TIMEOUT)).isEmpty();
  }

  @Test
  void deletesMoreBindingsThanFitInOneWrite() throws TimeoutException {
    for (int i = 0; i < 130; i++) {
      createBinding("viewer", "anne", new ResourceName("projects", "project-" + i));
    }
    List<Binding> bindings = iam.getBindingClient().listByAccount("anne").await(TIMEOUT);

    assertThat(bindings).hasSize(130);
    iam.getBindingClient().delete(bindings).await(TIMEOUT);
    assertThat(iam.getBindingClient().listByCollection("projects").await(TIMEOUT)).isEmpty();
    assertThat(iam.getBindingClient().listByRole("viewer").await(TIMEOUT)).isEmpty();
  }

  @Test
  void announcesEachChange() throws TimeoutException {
    AtomicInteger messages = new AtomicInteger();
    vertx.eventBus().localConsumer(iam.getAccessClient().getAddress(), _ -> messages.incrementAndGet());
    setRole("viewer", "alarms.get");
    createBinding("viewer", "anne", LEDGER);

    Awaitility.await().atMost(TIMEOUT).untilAsserted(() -> assertThat(messages).hasValue(2));
  }

  @Test
  void keepsTheRolesAndBindingsAfterARestart() throws TimeoutException {
    setRole("viewer", "alarms.get");
    createBinding("viewer", "anne", LEDGER);
    restartIam();

    assertThat(isAllowed("anne", "alarms.get", LEDGER, INSTALLATION)).isTrue();
    assertThat(iam.getRoleClient().list().await(TIMEOUT)).containsExactly(role("viewer", "alarms.get"));
  }
}
