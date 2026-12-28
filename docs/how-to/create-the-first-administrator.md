# Create the first administrator

A new backend has no accounts. Your application creates the first administrator when it starts, as the service itself.

1. Define the [collection of accounts](define-the-accounts.md), and save it.

2. Create the role, the account, and the binding:

   ```java
   ServiceBackend backend = connection.asService();
   backend.role("administrator").setPermissions(
           "users.get", "users.create", "users.update", "users.manage",
           "roles.get", "roles.update", "roles.delete",
           "bindings.get", "bindings.create", "bindings.delete")
       .compose(_ -> backend.accounts("users").createIfAbsent(
           new JsonObject().put("id", "admin").put("username", "admin"), password).save())
       .compose(_ -> backend.access().binding("administrator", "admin").create());
   ```

   You can run this code at every start. `createIfAbsent` does not change an account that exists. When the administrator
   has changed their password, it is therefore not reset. `setPermissions` replaces the permissions of the role, so the
   role always has the ones in your code.

Add the permissions of your other collections to the role, such as `alarms.get`. An account can only grant permissions
that it has itself.

> [!WARNING]
> The permission in the rule for `MANAGE` allows someone to set the password of every account, and therefore to sign in
> as anyone. Grant it only to administrators.
