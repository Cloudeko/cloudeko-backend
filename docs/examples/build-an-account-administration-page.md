# Build an account administration page

On this page, administrators find accounts, add people, and disable accounts. Your server makes every call with the
access token of the administrator, so the backend checks their permissions.

The example uses the collection `users` from [Define the accounts](../how-to/define-the-accounts.md).

## Allow administrators to use the page

Create a role with the permissions that the rules of the collection use, and bind it to the administrators:

```java
own.role("account-manager").setPermissions(
    "users.get", "users.create", "users.update", "users.manage");
own.access().binding("account-manager", "anne").create();
```

> [!WARNING]
> An account with the permission `users.manage` can set the password of every other account.

## List and search accounts

1. Read one page of accounts. The token of the first page is an empty string:

   ```java
   Backend admin = connection.asSubject(accessToken);
   AccountCollection<JsonObject> users = admin.accounts("users");

   RecordQuery<JsonObject> query = users.query().orderBy("username");
   query.page(50, pageToken)
       .onSuccess(page -> show(page.records(), page.nextToken()));
   ```

   The call fails with `PERMISSION_DENIED` when the person does not have the permission `users.get`.

2. Add a filter when the administrator enters a search text:

   ```java
   String text = search.toLowerCase(Locale.ROOT);
   query = query.where(Filter.or(
       Filter.contains("username", text),
       Filter.contains("email", text)));
   ```

   The backend stores usernames and email addresses in lower case, so convert the text to lower case as well. A text
   that contains a `*` fails with an `IllegalArgumentException`.

## Add a person

You can add a person in two ways. In both cases, the person chooses their own password.

- **With an invitation**: Create the account without a password. Then send the person an email with a link to the page
  where people [recover their password](../how-to/build-a-login-page.md#recover-a-password). They choose their first
  password there:

  ```java
  users.create(new JsonObject()
      .put("username", "eva")
      .put("email", "eva@example.com")).save()
      .onSuccess(account -> mail.sendInvitation(account.getString("email")));
  ```

- **With a temporary password**: Create the account with a password, and make the password expire. The person must
  choose another one when they sign in for the first time:

  ```java
  users.create(new JsonObject().put("username", "eva"), temporaryPassword)
      .save()
      .compose(account -> users.record(account.getString("id"))
          .requireNewPassword());
  ```

## Add actions for an account

The following table shows the calls for the buttons of an account. `eva` is `users.record(id)`:

| Button               | Call                                    | What it does                                                   |
| -------------------- | --------------------------------------- | -------------------------------------------------------------- |
| Disable              | `eva.disable()`                         | Ends the sessions of the account and prevents a new sign-in    |
| Enable               | `eva.enable()`                          | Allows the person to sign in again                             |
| Require new password | `eva.requireNewPassword()`              | Ends the sessions and makes the password expire                |
| Sign out everywhere  | `eva.sessions().end()`                  | Ends all sessions of the account                               |
| Remove lost phone    | `eva.factor(factorId).delete()`         | Deletes a factor, such as the authenticator app on the phone   |
| Delete               | `eva.delete()`                          | Deletes the account with its password, sessions, and bindings  |

`eva.factors().list()` returns the factors with their ids.

`disable` and `enable` require the permissions `users.update` and `users.manage`. `delete` requires a rule for the
action `DELETE`, which the example collection does not have. All other calls require `users.manage`.

## Related

- [Build a role editor](build-a-role-editor.md)
- [Build an account settings page](build-an-account-settings-page.md)
