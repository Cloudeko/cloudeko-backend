# Use the Java client

A service uses the class `BackendClient` to work with records, accounts, and roles. It is a Vert.x client. When the
connection to the backend is lost, it connects again.

## Connect to the backend

1. Import the Vert.x BOM `io.vertx:vertx-dependencies` 5.2.5 or later, and add the dependencies:

   <!-- x-release-please-released-start-version -->
   ```xml
   <dependency>
     <groupId>dev.cloudeko</groupId>
     <artifactId>cloudeko-backend-api</artifactId>
     <version>0.3.0</version>
   </dependency>
   <dependency>
     <groupId>io.vertx</groupId>
     <artifactId>vertx-grpc-client</artifactId>
   </dependency>
   ```
   <!-- x-release-please-released-end -->

2. If your application is a named module, require the API:

   ```java
   requires dev.cloudeko.backend.api;
   ```

3. Connect with the name of your service. Then choose who makes the calls:

   ```java
   BackendClient client = BackendClient.create(vertx,
       new BackendClientOptions().setSocket("/var/lib/cloudeko/backend/backend.sock"));

   client.connect("alarm").onSuccess(connection -> {
     Backend anne = connection.asSubject(token);
     ServiceBackend own = connection.asService();
   });
   ```

   - `asSubject` makes calls for the account that the token identifies. The rules of the collections apply. The token is
     an access token or a Transaction Token.
   - `asService` makes calls for the service itself, which can do everything. Only a `ServiceBackend` can [save
     collections](create-collections.md) and [run triggers](react-to-writes.md#run-a-trigger).

4. Close the client when the program stops. This also ends its watches and triggers:

   ```java
   client.close();
   ```

## Choose the type of the records

The type depends on how the [collection was created](create-collections.md). A collection with fields has JSON objects,
and a collection from a proto file has messages:

```java
RecordCollection<JsonObject> pumps = anne.collection("pumps");
RecordCollection<Alarm> alarms = anne.collection(Alarm.getDefaultInstance());
```

All calls on this page work with both types.

## Read records

Read a single record by its id, or use a query to find records:

```java
alarms.record(id).get();

RecordQuery<Alarm> active = alarms.query()
    .where("project_id = {} AND state = {}", project, Alarm.State.ACTIVE)
    .orderBy("create_time desc");
active.page(50, "");
active.count();
active.stream().handler(alarm -> show(alarm));
```

`get` fails with `NOT_FOUND` when the record does not exist.

A filter is written in the language of [AIP-160](https://google.aip.dev/160). Strings are in single or double quotes.
Write `{}` in place of a value, and pass the value as an argument. Never concatenate a value into the filter, because it
could then change the meaning of the filter.

In a filter, `*` is a wildcard, as in `signal = 'boiler/*'`. It only works in the text of the filter. A value that
contains a `*` fails with an `IllegalArgumentException`.

When code decides which conditions a filter has, use the class `Filter` of `cloudeko-database`:

```java
RecordQuery<Alarm> query = alarms.query().where(Filter.eq("project_id", project));
if (onlyOpen) {
  query = query.where(Filter.in("state", List.of(Alarm.State.ACTIVE, Alarm.State.ACKNOWLEDGED)));
}
```

You can call `where` several times, and a record must then match every filter. This makes it safe to add a filter that
comes from a user, because it can never find more records than the first one:

```java
alarms.query().where("project_id = {}", project).where(request.getFilter());
```

A filter that is not valid fails with an `IllegalArgumentException`. A `Filter` that only works inside a database, such
as a subquery, fails in the same way.

## Write records

Create or update a record, and call `save` to send the write:

```java
alarms.create(alarm)
    .time("expire_time").setNowPlus(Duration.ofDays(7))
    .save();

alarms.record(id).update()
    .set("state", Alarm.State.ACKNOWLEDGED)
    .string("acknowledged_by").setSubject()
    .number("occurrence_count").increment(1)
    .save();
```

The backend computes the values of `setSubject`, `setNow`, `setNowPlus`, `increment`, and `decrement` when it stores the
record. All services therefore use the same clock, and two services can add to a number at the same time without losing
one of the amounts.

When a new value depends on the current one, pass a function to `update`:

```java
alarms.record(id).update(alarm -> alarm.toBuilder().setSignal(rename(alarm.getSignal())).build());
```

The client reads the record, applies the function, and saves the new record. When someone else changes the record at the
same time, the client tries again, up to five times in total. The function can run several times, so it must not have
side effects.

## Save several writes together

A batch saves either all of its writes or none:

```java
own.batch()
    .require(projects.query().where("id = {} AND state = {}", project, Project.State.ACTIVE))
    .add(secrets.create(secret))
    .add(alarms.query().where("project_id = {}", project).update().set("state", Alarm.State.CLEARED))
    .send();
```

`require` adds a condition. In this example, the batch is saved only when the project is active. Otherwise it fails with
`FAILED_PRECONDITION`. No one else can change the project until the batch is saved.

## Check a permission

The backend checks the rules of the collections by itself. Check a permission in your code only for an action that is
not a call to the backend, such as an export:

```java
anne.collection(Project.getDefaultInstance()).record("ledger").access().hasPermission("alarms.export");
```

A collection must declare this permission with `addPermission`.

## Verify a token

`connection.authentication()` returns an `AuthenticationProvider` of Vert.x. Use it with any Vert.x handler that
requires one, or call it directly:

```java
connection.authentication()
    .authenticate(new TokenCredentials(token))
    .map(User::subject);
```

The subject is the id of the account. The token is an access token or a Transaction Token.

## Grant a role

Set the permissions of a role, and bind the role to an account. The binding applies to one record or to the whole
installation:

```java
Access ledger = own.collection(Project.getDefaultInstance()).record("ledger").access();

own.role("operator").setPermissions("alarms.get", "alarms.update");
ledger.binding("operator", "anne").create();
own.access().binding("administrator", "anne").create();
```

The first binding grants the role `operator` on the project `ledger`. The second one grants the role `administrator` on
the whole installation. `setPermissions` creates the role when it does not exist, and otherwise replaces its
permissions.

To list bindings, start from the record, the role, or the account:

```java
ledger.bindings().list();                      // who has a role on the project
own.role("operator").bindings().list();        // who has the role
own.accounts("users").record("anne").bindings().list();   // which roles the account has
```

`ledger.binding("operator", "anne").delete()` takes the role away again. The next call of the account no longer has its
permissions.

Roles and bindings are not records. You cannot filter or watch them, and they cannot be part of a batch. When you create
a project and grant a role to its owner, create the project first, and the binding after it.

## Handle errors

When the backend rejects a call, the future fails with a `BackendException`. Its `getStatus()` returns one of the
statuses in [Backend service](../reference/backend-service.md#errors).

When the backend is not running, a call fails with the error of the connection. The next call tries to connect again.
