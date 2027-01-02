# Sign in to another application

People can use their account to sign in to another application that supports OpenID Connect, such as Grafana. The
backend calls such an application a client application.

1. Make the HTTP address of the backend available over HTTPS. The backend does not support TLS, so put a reverse proxy
   with a certificate in front of the address in the setting `listen`. The setting `identity.issuer` must be the public
   URL, such as `https://auth.example.com`.

2. Create the client application and its secret:

   ```java
   own.clientApplications().create(ClientApplication.newBuilder().setId("grafana").setDisplayName("Grafana")
       .addRedirectUrls("https://grafana.example.com/login/generic_oauth")
       .addScopes("openid").addScopes("profile").addScopes("email").build()).save();
   own.clientApplication("grafana").renewSecret();
   ```

   An application that runs in a browser or on a phone cannot keep a secret. Create it with `setPublic(true)`, and skip
   `renewSecret`.

3. Configure the other application with the issuer, the client ID `grafana`, and the secret. It reads all other settings
   from `<ISSUER>/.well-known/openid-configuration`. Enable Proof Key for Code Exchange (PKCE) with the method `S256`,
   because the backend requires it.

4. Extend your login page. The backend sends the browser to it with the id of the flow in the parameter `flow`. When the
   flow is complete, send the browser to the redirect URL of the flow:

   ```java
   authentication.flow(id).get()
       .compose(flow -> flow.password(username, password))
       .onSuccess(flow -> {
         if (flow.getStatus() == Status.COMPLETE) {
           redirect(flow.getRedirectUrl());
         }
       });
   ```

   Only use the redirect URL of the flow, never one from a parameter of the page. `getClientName()` returns the name of
   the client application, so that you can show it. The flow also has tokens, so you can sign the person in to your own
   application at the same time. In a sign-in from a command-line tool, `getTokens()` returns `null`.

While the session exists, the person can sign in to other client applications without entering their password again. The
backend does not ask the person for consent, because only an account with the permission `clients.create` can add a
client application.

## Related

- [Sign in from a command-line tool](sign-in-from-a-command-line-tool.md)
- [Build a page for client applications](../examples/build-a-page-for-client-applications.md)
