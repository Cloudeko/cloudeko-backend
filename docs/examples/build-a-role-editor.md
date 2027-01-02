# Build a role editor

With a role editor, administrators create their own roles, such as `shift-supervisor`, and grant them to people. Your
application only chooses the permissions. The backend stores the roles.

## Allow administrators to use the editor

Give the administrators the permissions for roles and bindings, and every permission that they can put into a role:

```java
own.role("administrator").setPermissions(
    "roles.get", "roles.update", "roles.delete",
    "bindings.get", "bindings.create", "bindings.delete",
    "users.get", "alarms.get", "alarms.update");
own.access().binding("administrator", "anne").create();
```

People can only grant what they have. When Anne adds a permission to a role that she does not have herself, the call
fails with `PERMISSION_DENIED`.

## Show the roles

1. List the roles:

   ```java
   Backend admin = connection.asSubject(accessToken);

   admin.roles().list().onSuccess(roles -> roles.forEach(role ->
       show(role.getId(), role.getPermissionsList())));
   ```

2. List the permissions of the administrator, and show a checkbox for each one. These are exactly the permissions that
   the administrator can add to a role:

   ```java
   admin.access().permissions().list()
       .onSuccess(permissions -> showCheckboxes(permissions));
   ```

## Save and delete a role

Save the selected permissions. This creates the role, or replaces the permissions of an existing one:

```java
admin.role("shift-supervisor").setPermissions("alarms.get", "alarms.update");
```

The change applies to the next call of everyone who has the role.

`admin.role("shift-supervisor").delete()` deletes the role. It fails with `FAILED_PRECONDITION` while someone has the
role. To show who has it, call `admin.role("shift-supervisor").bindings().list()`.

> [!NOTE]
> When your application calls `setPermissions` at every start, it overwrites the changes that administrators have made
> to this role. Use this only for roles that nobody changes in the editor.

## Grant a role to a person

Bind the role to an account. The role applies to the whole installation, or to a single record:

```java
admin.access().binding("shift-supervisor", accountId).create();
admin.collection("projects").record("ledger").access()
    .binding("shift-supervisor", accountId).create();
```

`delete` on the same reference removes the role from the person. To show all roles of a person, call
`admin.accounts("users").record(accountId).bindings().list()`.

## Related

- [Collections and permissions](../concepts/collections-and-permissions.md)
- [Share a document](share-a-document.md)
