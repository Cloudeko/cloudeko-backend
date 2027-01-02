# Cloudeko Backend

Cloudeko Backend stores the data and the accounts of an application, so that its services do not need their own database
code, permission checks, or sign-in. It runs next to the services on one machine, and uses PostgreSQL, MariaDB, SQL
Server, or SQLite.

- **Collections**: A service defines its records in code, and the backend creates and changes the tables.
- **Rules**: Each collection has rules that decide which accounts can read or change a record.
- **Accounts**: Accounts have the fields that you choose, and people sign in with passwords, passkeys, or an identity
  provider.
- **Changes**: A service can watch records, or run a function for every write.

This example defines two collections and creates a record in each of them:

```java
backend.collections().save(
    new Collection("projects")
        .addField(new TextField("name").setRequired(true).setMax(200))
        .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("projects.get", "id")),
    new Collection("alarms")
        .addField(new TextField("signal").setRequired(true).setMax(200))
        .addField(new SelectField("state", "active", "acknowledged").setRequired(true))
        .addField(new RelationField("project", "projects").setRequired(true).setCascadeDelete(true))
        .addUniqueIndex("project", "signal")
        .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("alarms.get", "project"))
        .addRule(new Rule(Action.UPDATE).setPermission("alarms.update", "project")));

backend.batch()
    .add(backend.collection("projects").create(new JsonObject().put("id", "ledger").put("name", "Ledger")))
    .add(backend.collection("alarms").create(
        new JsonObject().put("project", "ledger").put("signal", "pump-3").put("state", "active")))
    .send();
```

The rules in this example use roles. A person whose role on the project `ledger` has the permission `alarms.update` can
change the alarm. The backend checks this, so the service needs no code for it.

You can also define a collection with a message from a proto file. The compiler then checks the names and types of the
fields:

```java
backend.collections().save(Alarm.getDefaultInstance());
```

## Get started

1. Download the binary for your system from the latest release: `cloudeko-backend-linux-x64.tar.gz`,
   `cloudeko-backend-linux-arm64.tar.gz`, or `cloudeko-backend-windows-x64.zip`.

2. Create the file `settings.json`:

   ```json
   {
     "database": {"url": "sqlite:backend.db"},
     "listen": "127.0.0.1:9110",
     "identity": {
       "issuer": "http://localhost:9110",
       "loginUrl": "http://localhost:8080/login",
       "relyingParty": {"id": "localhost", "name": "Plant", "origins": ["http://localhost:8080"]}
     }
   }
   ```

   Every setting can also be an environment variable, which keeps passwords out of the file. For more information, refer
   to [Command](docs/reference/command.md#environment-variables).

3. Start the backend with a data folder, the path of its socket, and the settings file:

   ```sh
   cloudeko-backend /var/lib/cloudeko/backend /var/lib/cloudeko/backend/backend.sock settings.json
   ```

4. Add the [Java client](docs/how-to/use-the-java-client.md) to your service, and connect:

   ```java
   BackendClient client = BackendClient.create(vertx,
       new BackendClientOptions().setSocket("/var/lib/cloudeko/backend/backend.sock"));

   client.connect("alarm").onSuccess(connection -> {
     ServiceBackend backend = connection.asService();
   });
   ```

5. [Create your collections](docs/how-to/create-collections.md).

## Modules

| Module                  | Content                                                                                   |
| ----------------------- | ----------------------------------------------------------------------------------------- |
| `cloudeko-backend-api`  | The Java client `BackendClient`, and the gRPC API in [proto/](proto/) with its Java classes |
| `cloudeko-backend`      | The backend service                                                                       |
| `cloudeko-backend-dist` | The command `cloudeko-backend` and its native binary                                      |

## Documentation

- Concept: [Collections and permissions](docs/concepts/collections-and-permissions.md)
- Concept: [Sign-in and tokens](docs/concepts/sign-in-and-tokens.md)
- How to: [Create collections](docs/how-to/create-collections.md)
- How to: [Use the Java client](docs/how-to/use-the-java-client.md)
- How to: [React to writes](docs/how-to/react-to-writes.md)
- How to: [Define the accounts](docs/how-to/define-the-accounts.md)
- How to: [Create the first administrator](docs/how-to/create-the-first-administrator.md)
- How to: [Build a login page](docs/how-to/build-a-login-page.md)
- How to: [Sign in to another application](docs/how-to/sign-in-to-another-application.md)
- How to: [Sign in from a command-line tool](docs/how-to/sign-in-from-a-command-line-tool.md)
- How to: [Build the native image](docs/how-to/build-the-native-image.md)
- Example: [Build an account administration page](docs/examples/build-an-account-administration-page.md)
- Example: [Build a role editor](docs/examples/build-a-role-editor.md)
- Example: [Build an account settings page](docs/examples/build-an-account-settings-page.md)
- Example: [Build a page for client applications](docs/examples/build-a-page-for-client-applications.md)
- Example: [Share a document](docs/examples/share-a-document.md)
- Example: [Show a live list](docs/examples/show-a-live-list.md)
- Reference: [Command](docs/reference/command.md)
- Reference: [Collections](docs/reference/collections.md)
- Reference: [Backend service](docs/reference/backend-service.md)

## Run the tests

The tests require Java 25, Maven 3.9 or later, and Docker, which runs PostgreSQL, MariaDB, and SQL Server:

```sh
mvn verify
```

## License

[Apache License 2.0](LICENSE)
