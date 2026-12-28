package dev.cloudeko.backend.tests.account;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.backend.account.internal.Account;
import dev.cloudeko.backend.account.internal.AccountService;
import dev.cloudeko.backend.api.v1.ClientApplication;
import dev.cloudeko.backend.api.v1.CreateRecord;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.tests.record.RecordDatabaseTest;
import dev.cloudeko.iam.authentication.v1.Factor;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class AccountDatabaseTest extends RecordDatabaseTest {

  private static final String PASSWORD = "correct horse";
  private static final User ANNE = User.newBuilder().setId("anne").setUsername("Anne").setEmail("Anne@example.com")
      .setPhone("+420 123 456 789").build();

  @BeforeEach
  void saveAccounts() throws TimeoutException {
    savePeopleCollections();
  }

  private User writeAccount(User account) throws TimeoutException {
    return readAccount(create(account));
  }

  private User readAccount(Write write) throws TimeoutException {
    return read(write(ALARM_SERVICE, write).getFirst().getRecords(0), User.getDefaultInstance());
  }

  private List<Factor.Kind> listFactors(String account) throws TimeoutException {
    return iam.getAccountClient().listFactors(new AccountName(account)).await(TIMEOUT).stream().map(Factor::getKind).toList();
  }

  @Test
  void createsAnAccountWithItsPassword() throws TimeoutException {

    User account = readAccount(create(ANNE, PASSWORD));

    assertThat(account.getUsername()).isEqualTo("anne");
    assertThat(account.getEmail()).isEqualTo("anne@example.com");
    assertThat(account.getPhone()).isEqualTo("+420 123 456 789");
    assertThat(account.getEtag()).isNotEmpty();
    assertThat(account.hasCreateTime()).isTrue();
    assertThat(listFactors("anne")).containsExactly(Factor.Kind.PASSWORD);
  }

  @Test
  void createsAnAccountWithoutAPassword() throws TimeoutException {
    User account = writeAccount(User.newBuilder().setEmail("bob@example.com").build());

    assertThat(account.getId()).startsWith("account-");
    assertThat(listFactors(account.getId())).isEmpty();
  }

  @Test
  void refusesANameThatAnotherAccountHas() throws TimeoutException {
    writeAccount(ANNE);

    assertFailure(failWrite(ALARM_SERVICE, create(User.newBuilder().setId("b").setUsername("aNNE").build())),
        GrpcStatus.ALREADY_EXISTS);
    assertFailure(failWrite(ALARM_SERVICE, create(User.newBuilder().setId("b").setEmail("anne@EXAMPLE.com")
        .build())), GrpcStatus.ALREADY_EXISTS);
  }

  @Test
  void freesANameThatAnAccountGivesUp() throws TimeoutException {
    writeAccount(ANNE);

    write(ALARM_SERVICE, update(User.newBuilder().setId("anne").setUsername("anna").build(), "username"), create(
        User.newBuilder().setId("bob").setUsername("anne").build()));

    assertThat(list(ALARM_SERVICE, User.getDefaultInstance(), "")).extracting(User::getUsername).containsExactly(
        "anna", "anne");
  }

  @Test
  void keepsTheFirstPasswordWhenTheAccountIsSeededAgain() throws TimeoutException {
    write(ALARM_SERVICE, createIfAbsent(ANNE, PASSWORD));

    long count = write(ALARM_SERVICE, createIfAbsent(ANNE, "another password"))
        .getFirst().getCount();

    assertThat(count).isZero();
    assertThat(listFactors("anne")).containsExactly(Factor.Kind.PASSWORD);
  }

  @ParameterizedTest
  @ValueSource(strings = { "Anne", "1anne", "anne-", "an ne", "anne_b" })
  void refusesAnIdThatIamCannotHave(String id) {
    assertFailure(failWrite(ALARM_SERVICE, create(User.newBuilder().setId(id).setUsername("x").build())),
        GrpcStatus.INVALID_ARGUMENT, "'id'");
  }

  @Test
  void refusesAccountsThatNobodyCanSignInTo() throws TimeoutException {
    writeAccount(User.newBuilder().setId("bob").setUsername("bob").build());

    assertFailure(failWrite(ALARM_SERVICE, create(User.newBuilder().setId("a").build())),
        GrpcStatus.INVALID_ARGUMENT, "'username'", "'email'");
    assertFailure(failWrite(ALARM_SERVICE, create(User.newBuilder().setId("a").setUsername("a@b").build())),
        GrpcStatus.INVALID_ARGUMENT, "'username'");
    assertFailure(failWrite(ALARM_SERVICE, create(User.newBuilder().setId("a").setEmail("example.com").build())),
        GrpcStatus.INVALID_ARGUMENT, "'email'");
    assertFailure(failWrite(ALARM_SERVICE, create(User.newBuilder().setId("a").setUsername("a").build(), "short")),
        GrpcStatus.INVALID_ARGUMENT, "password");
    assertFailure(failWrite(ALARM_SERVICE, update(User.newBuilder().setId("bob").build(), "username")),
        GrpcStatus.INVALID_ARGUMENT, "'username'");
  }

  @ParameterizedTest
  @ValueSource(strings = { "/login", "grafana", "https://grafana.example.com/#a", "mailto:a@example.com", "https://a b" })
  void refusesARedirectUrlThatNoBrowserReturnsTo(String url) {
    assertFailure(failWrite(ALARM_SERVICE, create(ClientApplication.newBuilder().setId("grafana").addRedirectUrls(url)
        .build())), GrpcStatus.INVALID_ARGUMENT, "'" + url + "'");
  }

  @Test
  void createsAClientApplication() throws TimeoutException {
    ClientApplication grafana = ClientApplication.newBuilder().setId("grafana").addRedirectUrls(
        "https://grafana.example.com/login").addScopes("openid").addScopes("profile").build();

    write(ALARM_SERVICE, create(grafana));

    assertThat(list(ALARM_SERVICE, ClientApplication.getDefaultInstance(), "")).singleElement().satisfies(
        client -> assertThat(client.getScopesList()).containsExactly("openid", "profile"));
    assertFailure(failWrite(ALARM_SERVICE, update(grafana.toBuilder().addScopes("admin").build(), "scopes")),
        GrpcStatus.INVALID_ARGUMENT, "'admin'");
  }

  @Test
  void keepsAPasswordOutOfOtherCollections() throws TimeoutException {
    Write project = Write.newBuilder()
        .setCreate(CreateRecord.newBuilder().setRecord(toAny(Project.newBuilder().setId("ledger").build()))
            .setPassword(PASSWORD))
        .build();

    assertFailure(failWrite(ALARM_SERVICE, project), GrpcStatus.INVALID_ARGUMENT, "'password'");
    assertThat(list(ALARM_SERVICE, Project.getDefaultInstance(), "")).isEmpty();
  }

  @Test
  void updatesAnAccountByItsUsername() throws TimeoutException {
    writeAccount(ANNE);

    User renamedUser = readAccount(upsert(ANNE.toBuilder().setDisplayName("Anne Novak").build()));

    assertThat(renamedUser.getDisplayName()).isEqualTo("Anne Novak");
    assertThat(backend.accounts.get("anne").await(TIMEOUT).displayName()).isEqualTo("Anne Novak");
  }

  @Test
  void refusesToTakeTheNameOfAnotherAccountInAnUpsert() throws TimeoutException {
    writeAccount(ANNE);
    User bob = writeAccount(User.newBuilder().setId("bob").setUsername("bob").build());

    assertFailure(failWrite(ALARM_SERVICE, upsert(bob.toBuilder().setUsername("anne").clearEtag().build())),
        GrpcStatus.ALREADY_EXISTS);
    assertFailure(failWrite(ALARM_SERVICE, upsert(User.newBuilder().setId("carl").setUsername("anne").build())),
        GrpcStatus.ALREADY_EXISTS);
    assertThat(list(ALARM_SERVICE, User.getDefaultInstance(), "")).extracting(User::getUsername).containsExactly("anne",
        "bob");
  }

  @Test
  void deletesEverythingAboutAnAccount() throws TimeoutException {
    write(ALARM_SERVICE, create(ANNE, PASSWORD));

    write(ALARM_SERVICE, delete(User.getDefaultInstance(), "anne", ""));
    User secondUser = writeAccount(ANNE);

    assertThat(secondUser.getUsername()).isEqualTo("anne");
    assertThat(listFactors("anne")).isEmpty();
  }

  @Test
  void hasNoAccountsWithoutACollectionForThem() throws TimeoutException {
    deleteCollection("people", "example.people.v1.User");

    assertThat(catalog.findAccountCollection()).isEmpty();
    assertFailure(failWrite(ALARM_SERVICE, create(ANNE)), GrpcStatus.NOT_FOUND, "'example.people.v1.User'");
  }

  @Test
  void findsAnAccountByItsUsernameAndEmailInAnyCase() throws TimeoutException {
    writeAccount(ANNE);
    AccountService accounts = backend.accounts;

    for (String identifier : List.of("anne", "ANNE", " Anne ", "anne@example.com", "Anne@Example.com")) {
      assertThat(accounts.findByIdentifier(identifier).await(TIMEOUT)).map(Account::id).contains("anne");
    }
    for (String identifier : List.of("", "ann", "anne@", "example.com")) {
      assertThat(accounts.findByIdentifier(identifier).await(TIMEOUT)).isEmpty();
    }
  }

  @Test
  void storesAUsernameAndAnEmailInLowerCase() throws TimeoutException {
    writeAccount(User.newBuilder().setId("bob").setUsername("BOB").build());

    User changedUser = readAccount(update(User.newBuilder().setId("bob").setUsername("Robert").setEmail("Bob@EXAMPLE.com")
        .build(), "username", "email"));
    User userWithoutUsername = readAccount(update(User.newBuilder().setId("bob").build(), "username"));

    assertThat(changedUser.getUsername()).isEqualTo("robert");
    assertThat(changedUser.getEmail()).isEqualTo("bob@example.com");
    assertThat(userWithoutUsername.getUsername()).isEmpty();
  }

  @Test
  void letsManyAccountsHaveNoUsernameOrNoEmail() throws TimeoutException {
    write(ALARM_SERVICE, create(User.newBuilder().setId("a").setUsername("a").build()), create(User.newBuilder().setId("b")
        .setUsername("b").build()), create(User.newBuilder().setId("c").setEmail("c@example.com").build()), create(
            User
                .newBuilder().setId("d").setEmail("d@example.com").build()));

    assertThat(list(ALARM_SERVICE, User.getDefaultInstance(), "")).hasSize(4);
    assertThat(backend.accounts.findByIdentifier("").await(TIMEOUT)).isEmpty();
  }

  @Test
  void leavesNoPasswordBehindWhenTheCreationFails() throws TimeoutException {
    writeAccount(User.newBuilder().setId("bob").setUsername("bob").build());
    User copy = User.newBuilder().setId("carl").setUsername("bob").build();

    assertFailure(failWrite(ALARM_SERVICE, create(copy, PASSWORD)), GrpcStatus.ALREADY_EXISTS);

    assertThat(backend.accounts.find("carl").await(TIMEOUT)).isEmpty();
    assertThat(listFactors("carl")).isEmpty();
    writeAccount(copy.toBuilder().setUsername("carl").build());
    assertThat(listFactors("carl")).isEmpty();
  }

  @Test
  void givesANewAccountNothingThatAnEarlierOneLeftBehind() throws TimeoutException {
    iam.getAccountClient().create(new AccountName("anne")).await(TIMEOUT);
    iam.getExchangeClient().setPassword(new AccountName("anne"), "battery staple").await(TIMEOUT);

    writeAccount(ANNE);

    assertThat(listFactors("anne")).isEmpty();
  }

  @Test
  void refusesToReplaceAnAccountInOneBatch() throws TimeoutException {
    write(ALARM_SERVICE, create(ANNE, PASSWORD));

    Throwable failure = failWrite(ALARM_SERVICE, delete(User.getDefaultInstance(), "anne", ""), create(ANNE));

    assertFailure(failure, GrpcStatus.INVALID_ARGUMENT, "'anne'", "same batch");
    assertThat(listFactors("anne")).containsExactly(Factor.Kind.PASSWORD);
  }

  @Test
  void keepsTheOtherWritesOfABatchWithADeletedAccount() throws TimeoutException {
    write(ALARM_SERVICE, create(ANNE, PASSWORD));

    write(ALARM_SERVICE, delete(User.getDefaultInstance(), "anne", ""), create(User.newBuilder().setId("bob").setUsername(
        "bob").build(), PASSWORD));

    assertThat(list(ALARM_SERVICE, User.getDefaultInstance(), "")).extracting(User::getId).containsExactly("bob");
    assertThat(listFactors("bob")).containsExactly(Factor.Kind.PASSWORD);
    assertThat(listFactors("anne")).isEmpty();
  }
}
