package dev.cloudeko.backend.tests.database;

import dev.cloudeko.backend.tests.access.AccessDatabaseTest;
import dev.cloudeko.backend.tests.account.AccountAdministrationDatabaseTest;
import dev.cloudeko.backend.tests.account.AccountDatabaseTest;
import dev.cloudeko.backend.tests.client.AccountClientDatabaseTest;
import dev.cloudeko.backend.tests.client.ApplicationPageDatabaseTest;
import dev.cloudeko.backend.tests.client.CollectionClientDatabaseTest;
import dev.cloudeko.backend.tests.client.ConnectionClientDatabaseTest;
import dev.cloudeko.backend.tests.client.FilterClientDatabaseTest;
import dev.cloudeko.backend.tests.client.LoginPageDatabaseTest;
import dev.cloudeko.backend.tests.client.RecordClientDatabaseTest;
import dev.cloudeko.backend.tests.client.StreamClientDatabaseTest;
import dev.cloudeko.backend.tests.migration.CollectionServiceDatabaseTest;
import dev.cloudeko.backend.tests.openid.DeviceSignInDatabaseTest;
import dev.cloudeko.backend.tests.openid.OpenIdDatabaseTest;
import dev.cloudeko.backend.tests.record.RecordAccessDatabaseTest;
import dev.cloudeko.backend.tests.record.RecordWriteDatabaseTest;
import dev.cloudeko.backend.tests.record.WatchDatabaseTest;
import dev.cloudeko.backend.tests.service.ConnectionDatabaseTest;
import dev.cloudeko.backend.tests.signin.AccountFlowDatabaseTest;
import dev.cloudeko.backend.tests.signin.SessionDatabaseTest;
import dev.cloudeko.backend.tests.signin.SignInDatabaseTest;
import dev.cloudeko.backend.tests.signin.SignInServiceDatabaseTest;
import dev.cloudeko.backend.tests.signin.TransactionTokenDatabaseTest;
import dev.cloudeko.backend.tests.trigger.TriggerDatabaseTest;
import org.junit.jupiter.api.Nested;

public abstract class DatabaseSuite {

  protected abstract TestDatabase testDatabase();

  @Nested
  class Migrations extends MigratorDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class Collections extends CollectionServiceDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class Access extends AccessDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class LongLists extends LongListDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class RecordWrites extends RecordWriteDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class RecordAccess extends RecordAccessDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class Accounts extends AccountDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class SignIns extends SignInDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class ClientSignIns extends SignInServiceDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class AccountFlows extends AccountFlowDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class Transactions extends TransactionTokenDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class Watching extends WatchDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class Triggering extends TriggerDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class AccountAdministration extends AccountAdministrationDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class Connecting extends ConnectionDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class OpenId extends OpenIdDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class RecordClient extends RecordClientDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class FilterClient extends FilterClientDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class CollectionClient extends CollectionClientDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class ConnectionClient extends ConnectionClientDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class StreamClient extends StreamClientDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class AccountClient extends AccountClientDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class ApplicationPages extends ApplicationPageDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class LoginPage extends LoginPageDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class Sessions extends SessionDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }

  @Nested
  class DeviceSignIns extends DeviceSignInDatabaseTest {

    @Override
    protected TestDatabase testDatabase() {
      return DatabaseSuite.this.testDatabase();
    }
  }
}
