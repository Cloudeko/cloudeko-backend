package dev.cloudeko.backend.tests.database;

class SqliteSuiteTest extends DatabaseSuite {

  @Override
  protected TestDatabase testDatabase() {
    return new SqliteTestDatabase();
  }
}
