# Build a page for client applications

A client application is another application where people sign in with their account, such as Grafana. On this page,
administrators register client applications themselves, without a change to your code.

## Allow administrators to use the page

Create a role with the permissions for client applications, and bind it to the administrators:

```java
own.role("client-manager").setPermissions(
    "clients.get", "clients.create", "clients.update", "clients.delete");
own.access().binding("client-manager", "anne").create();
```

Check one of these permissions before you show a link to the page:

```java
Backend admin = connection.asSubject(accessToken);

admin.access().hasPermission("clients.get");
```

> [!WARNING]
> Grant these permissions only to administrators. The backend does not ask people for consent when they sign in to a
> client application, so an administrator must decide which applications to trust.

## Show the client applications

Client applications are records, so you list them with a query:

```java
admin.clientApplications().query().orderBy("display_name").page(50, "")
    .onSuccess(page -> page.records().forEach(client ->
        show(client.getId(), client.getDisplayName())));
```

## Register a client application

1. Create a form with the following fields:

   | Field         | Setter               | Value                                                                       |
   | ------------- | -------------------- | --------------------------------------------------------------------------- |
   | Client ID     | `setId`              | A short name that cannot be changed later, such as `grafana`                |
   | Name          | `setDisplayName`     | The name that people see on the login page                                  |
   | Redirect URLs | `addRedirectUrls`    | The URLs to which people can return after the sign-in                       |
   | Scopes        | `addScopes`          | `openid`, `profile`, and `email`                                            |
   | Public        | `setPublic`          | `true` for an application in a browser or on a phone, which cannot keep a secret |

2. Create the client application, and then its secret:

   ```java
   admin.clientApplications().create(ClientApplication.newBuilder()
       .setId("grafana")
       .setDisplayName("Grafana")
       .addRedirectUrls("https://grafana.example.com/login/generic_oauth")
       .addScopes("openid").addScopes("profile").addScopes("email")
       .build()).save()
       .compose(client -> admin.clientApplication(client.getId()).renewSecret())
       .onSuccess(secret -> showOnce(secret));
   ```

   Show the secret once, with a button to copy it. The backend cannot return it again. A public client application has
   no secret, so do not call `renewSecret` for it.

3. Show the administrator the other values that they need for the settings of the client application: the client ID,
   and the URL in the setting `identity.issuer`.

When the redirect URL is not valid or a scope does not exist, the call fails with `INVALID_ARGUMENT`. Show the message
next to the form.

## Renew the secret or delete the client application

Add a button for each of these calls:

```java
admin.clientApplication("grafana").renewSecret();
admin.clientApplication("grafana").delete();
```

After `renewSecret`, the previous secret does not work anymore. After `delete`, people cannot sign in to this client
application anymore.

## Allow a command-line tool

A command-line tool needs the option `setDeviceSignIn(true)`. Its tokens can do everything that the account can do. When
you add a checkbox for this option, explain this next to it. For more information, refer to [Sign in from a command-line
tool](../how-to/sign-in-from-a-command-line-tool.md).

## Related

- [Sign in to another application](../how-to/sign-in-to-another-application.md)
