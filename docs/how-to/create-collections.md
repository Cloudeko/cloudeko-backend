# Create collections

A service creates its collections itself, by calling `save` when it starts. The backend then creates or changes the
tables. There are no migration files to write and no commands to run.

## Save a collection

1. Connect as the service, and save the collections. You can save several at once, and they can refer to each other:

   ```java
   ServiceBackend backend = connection.asService();

   backend.collections().save(
       new Collection("projects")
           .addField(new TextField("name").setRequired(true).setMax(200)),
       new Collection("alarms")
           .addField(new TextField("signal").setRequired(true).setMax(200))
           .addField(new NumberField("priority").setInteger(true).setMin(1).setMax(5))
           .addField(new SelectField("state", "active", "acknowledged").setRequired(true))
           .addField(new TimeField("create_time").setNowOnCreate(true))
           .addField(new RelationField("project", "projects").setRequired(true).setCascadeDelete(true))
           .addUniqueIndex("project", "signal"));
   ```

   Run this code at every start. A collection that has not changed stays as it is. The fields `id` and `etag` are added
   automatically. For every type of field, refer to [Collections](../reference/collections.md).

2. Create and read records, which are JSON objects:

   ```java
   RecordCollection<JsonObject> projects = backend.collection("projects");
   RecordCollection<JsonObject> alarms = backend.collection("alarms");

   projects.create(new JsonObject().put("id", "ledger").put("name", "Ledger")).save();
   alarms.create(new JsonObject().put("project", "ledger").put("signal", "pump-3").put("state", "active")).save();
   alarms.query().where("project = {} AND state = 'active'", "ledger").page(50, "");
   ```

   Every call returns a `Future`. When one call depends on another, chain them with `compose`, or put both into a
   [batch](use-the-java-client.md#save-several-writes-together).

## Allow accounts to use the records

Without rules, only services can use the records. Add rules for the actions that accounts need:

```java
new Collection("alarms")
    .addField(new RelationField("project", "projects").setRequired(true))
    .addField(new TextField("reporter").setMax(63))
    .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("alarms.get", "project"))
    .addRule(new Rule(Action.UPDATE).setPermission("alarms.update", "project"))
    .addRule(new Rule(Action.UPDATE).setFilter("reporter = {subject}"));
```

In this example, the rules have the following effect:

- An account with the permission `alarms.get` on a project can list and read the alarms of this project. You choose the
  names of the permissions.
- An account with the permission `alarms.update` on the project can update them. The account whose id is in the field
  `reporter` can also do this, because one of the two rules is enough.
- Only services can create and delete alarms, because these actions have no rule.

For all settings of a rule, refer to [Rules](../reference/collections.md#rules). For more information about permissions
and roles, refer to [Collections and permissions](../concepts/collections-and-permissions.md).

## Change a collection

Change the definition in your code, and save it again. The backend compares it with the previous one and changes the
table. The records are kept.

**Caution:** When you remove a field, the next save deletes the field with all of its values. The backend does not ask
for confirmation. This also applies when an older version of your application starts and saves its definition again: the
backend then deletes the fields that only the newer version has.

You cannot rename a field. When you change its name, the backend adds a new field and removes the old one with its
values.

A save fails with `FAILED_PRECONDITION`, and changes nothing, in these cases:

- **Existing records do not fit the new definition.** For example, a field is now required, and some records have no
  value for it. The same applies when you make a text shorter than a value, or make a number whole while a value has
  decimal places. The message contains the name of the field. Change these records first, and then save the collection
  again.
- **A field has another type.** For example, a text cannot become a time. Use a field with another name instead. If you
  do not need the values, save the collection without the field first, and then save it with the new type.

A save ends the watches and triggers of the collections that it changes. The Java client starts them again
automatically.

To delete a collection with all of its records, call `delete`:

```java
backend.collections().collection("alarms").delete();
```

## Use messages from a proto file

You can also define a collection with a message in a proto file. The compiler then checks the names and types of the
fields in your code.

1. Write the messages. The options contain the same settings as the methods of `Collection`:

   ```proto
   import "cloudeko/backend/v1/options.proto";
   import "cloudeko/schema/v1/options.proto";

   message Project {
     option (cloudeko.schema.v1.table) = {};
     option (cloudeko.backend.v1.collection) = {
       rule: {actions: [LIST, VIEW] permission: "projects.get" field: "id"}
     };

     string id = 1 [(cloudeko.schema.v1.column) = {primary_key: true text: {length: 100}}];
     string etag = 2 [(cloudeko.schema.v1.column) = {text: {length: 50}}];
     string display_name = 3 [(cloudeko.schema.v1.column) = {text: {length: 200}}];
   }

   message Alarm {
     option (cloudeko.schema.v1.table) = {
       index: {fields: ["project_id", "signal"] unique: true}
     };
     option (cloudeko.backend.v1.collection) = {
       rule: {actions: [LIST, VIEW] permission: "alarms.get" field: "project_id"}
       rule: {actions: UPDATE permission: "alarms.update" field: "project_id"}
     };

     string id = 1 [(cloudeko.schema.v1.column) = {primary_key: true text: {length: 100}}];
     string etag = 2 [(cloudeko.schema.v1.column) = {text: {length: 50}}];
     string project_id = 3 [(cloudeko.schema.v1.column) = {
       text: {length: 100}
       foreign_key: {message: "example.alarm.v1.Project" on_delete: ACTION_CASCADE}
     }];
     string signal = 4 [(cloudeko.schema.v1.column) = {text: {length: 200}}];
   }
   ```

   The options are in two libraries. `cloudeko-backend-api` contains `cloudeko/backend/v1/options.proto`, and
   `cloudeko-schema-protobuf` contains `cloudeko/schema/v1/options.proto`.

2. Generate the Java classes in the same way as for your other proto files.

3. Save the messages, and use them as records:

   ```java
   backend.collections().save(Project.getDefaultInstance(), Alarm.getDefaultInstance());

   RecordCollection<Alarm> alarms = backend.collection(Alarm.getDefaultInstance());
   alarms.create(Alarm.newBuilder().setProjectId("ledger").setSignal("pump-3").build()).save();
   ```

Two things are different from a collection with fields:

- The name of the collection is the full name of the message, such as `example.alarm.v1.Alarm`.
- You can rename a field. The backend keeps its values as long as the number of the field stays the same.

## Related

- [Collections](../reference/collections.md)
- [Use the Java client](use-the-java-client.md)
- [Define the accounts](define-the-accounts.md)
