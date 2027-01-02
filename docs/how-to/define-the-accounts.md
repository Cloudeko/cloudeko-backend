# Define the accounts

The accounts of your application are records in a collection that you define. You choose the fields and the rules, and
the backend adds passwords, sessions, and the sign-in. An installation has one collection of accounts.

## Save the collection

1. Save a collection with the type `ACCOUNT`:

   ```java
   backend.collections().save(new Collection("users")
       .setType(Collection.Type.ACCOUNT)
       .addField(new TextField("display_name").setMax(200))
       .addField(new TextField("phone").setMax(30))
       .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("users.get"))
       .addRule(new Rule(Action.CREATE).setPermission("users.create"))
       .addRule(new Rule(Action.UPDATE).setPermission("users.update"))
       .addRule(new Rule(Action.MANAGE).setPermission("users.manage"))
       .addRule(new Rule(Action.VIEW, Action.UPDATE).setFilter("id = {subject}")));
   ```

   The fields `username`, `email`, and `disabled` are added automatically.

   With the last rule, people can read and update their own account. The action `MANAGE` is for everything that is
   related to the sign-in: the username, the email address, the password, the sessions, and the field `disabled`.
   Changing these requires the permission `users.manage`, also for a person's own account. People change their own
   password with the flow `change-password`.

2. Create an account with its first password:

   ```java
   AccountCollection<JsonObject> users = backend.accounts("users");

   users.create(new JsonObject().put("username", "anne").put("phone", phone), password).save();
   ```

   You can also create an account without a password. The person can then sign in after an administrator has set one, or
   after they have recovered it.

## Manage an account

An account is a record, so queries, updates, batches, watches, and triggers work in the same way as for other
collections. In addition, a reference to an account has methods for its password, its sessions, and its roles:

```java
AccountReference<JsonObject> anne = users.record(id);

anne.setPassword(password);
anne.requireNewPassword();
anne.sessions().list();
anne.sessions().end();
anne.bindings().list();
anne.update().set("disabled", true).save();
```

`requireNewPassword` makes the password expire and ends the sessions of the account. At the next sign-in, the person
enters the old password and then chooses a different one. The call fails with `FAILED_PRECONDITION` when the account
has no password. To choose a new password for the person, call `setPassword` instead.

When `disabled` is `true`, the sessions of the account end, and the person cannot sign in. When you delete an account,
the backend also deletes its password, its sessions, and its bindings.

## Usernames and email addresses

A person signs in with the username or with the email address. The backend stores both in lower case, so `Anne` and
`anne` are the same username. No two accounts can have the same username or the same email address. A write that
violates this fails with `ALREADY_EXISTS`. An account can have only one of them, or none.

## Change the collection later

To add, change, or remove your own fields, save the collection again. You cannot delete the collection while it has
accounts, and you cannot change the type of another collection to `ACCOUNT`.

## Use a message from a proto file

The collection of accounts can also be defined with a message. The message must declare the fields that the backend
needs. The columns of `username` and `email` need a length between 1 and 320:

```proto
message User {
  option (cloudeko.schema.v1.table) = {};
  option (cloudeko.backend.v1.collection) = {
    type: COLLECTION_TYPE_ACCOUNT
    rule: {actions: [LIST, VIEW] permission: "users.get"}
    rule: {actions: MANAGE permission: "users.manage"}
  };

  string id = 1 [(cloudeko.schema.v1.column) = {primary_key: true text: {length: 63}}];
  string etag = 2 [(cloudeko.schema.v1.column) = {text: {length: 50}}];
  string username = 3 [(cloudeko.schema.v1.column) = {text: {length: 100}}];
  string email = 4 [(cloudeko.schema.v1.column) = {text: {length: 200}}];
  bool disabled = 5 [(cloudeko.schema.v1.column) = {}];
  string phone = 6 [(cloudeko.schema.v1.column) = {text: {length: 30}}];
}
```

Then call `backend.accounts(User.getDefaultInstance())` to use the accounts.

## Related

- [Create the first administrator](create-the-first-administrator.md)
- [Build a login page](build-a-login-page.md)
- [Build an account administration page](../examples/build-an-account-administration-page.md)
- [Collections](../reference/collections.md)
