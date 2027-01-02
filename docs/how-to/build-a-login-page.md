# Build a login page

The login page is part of your application. The browser sends what the person entered to your server, and your server
passes it to the backend with the class `Authentication`. The browser never connects to the socket of the backend.

For an explanation of flows and their statuses, refer to [Sign-in and tokens](../concepts/sign-in-and-tokens.md).

## Sign in with a password

1. Start a flow. Keep its id, for example in a hidden field of the page, because the next request needs it:

   ```java
   Authentication authentication = connection.authentication();

   authentication.flows().start("sign-in").onSuccess(flow -> show(flow.getId(), flow.getStatus()));
   ```

2. When the person has sent their username and password, continue the flow. The status then says what to show next:

   ```java
   authentication.flow(id).get()
       .compose(flow -> flow.password(username, password))
       .onSuccess(flow -> {
         switch (flow.getStatus()) {
           case NEEDS_SECOND_FACTOR -> askForCode(flow);
           case NEEDS_NEW_PASSWORD -> askForNewPassword(flow);
           case COMPLETE -> signIn(flow.getTokens());
           default -> show(flow.getId(), flow.getStatus());
         }
       });
   ```

   When the password is wrong, the call fails with `PERMISSION_DENIED`, and the person can try again. After 5 wrong
   attempts, it fails with `RESOURCE_EXHAUSTED`. Start a new flow in this case.

3. When the flow is complete, store its tokens in cookies with the attributes `HttpOnly` and `Secure`, so that scripts
   cannot read them. Only the flow that `password` or another step returns has the tokens. `flow(id).get()` does
   not return them again.

4. Exchange the refresh token for new tokens before the access token expires:

   ```java
   authentication.refresh(refreshToken);
   ```

   A refresh token can be used once. When it is used a second time, someone has copied it, so the backend ends the
   session.

## Show where a person is signed in

The backend does not see the browser. To store the IP address and the user agent with the session, send them with each
step of the sign-in and with each refresh:

```java
Device device = Device.newBuilder()
    .setAddress(request.remoteAddress().hostAddress())
    .setUserAgent(Objects.requireNonNullElse(request.getHeader("User-Agent"), ""))
    .build();

authentication.flow(id).get().compose(flow -> flow.withDevice(device).password(username, password));
authentication.refresh(refreshToken, device);
```

Behind a reverse proxy, `remoteAddress()` is the address of the proxy. Read the address of the browser from the header
that your proxy sets, such as `X-Forwarded-For`.

You can then list the sessions of an account, and end one that the person does not recognize:

```java
AccountReference<User> anne = users.record("anne");

anne.sessions().list().onSuccess(sessions -> sessions.forEach(session ->
    show(session.getId(), session.getDevice().getUserAgent(), session.getDevice().getAddress(),
        session.getLastSeenTime())));
anne.session(sessionId).end();
```

## Sign in with a passkey

A passkey belongs to an account, so the person enters their username first. The next challenge then has the options for
`navigator.credentials.get()` in the browser:

```java
flow.identify(username);         // returns a flow whose challenge has getPasskeyOptions()
flow.passkey(credential);        // the credential that the browser returned, as JSON
```

The login page must be on one of the origins in the setting `identity.relyingParty.origins`.

## Sign in at an identity provider

This works for an account that was linked to the identity provider with the flow `add-provider`.

1. Register the URL `<ISSUER>/callback/<PROVIDER>` as a redirect URI at the identity provider.

2. Send the browser to the URL in the challenge of the identity provider. After the person has signed in there, the
   browser returns to the backend. The backend sends it to your login page with the parameters `flow`, `provider`,
   `code`, and `state`.

3. Continue the flow with these parameters:

   ```java
   authentication.flow(id).get().compose(flow -> flow.provider(provider, code, state));
   ```

## Recover a password

1. Start the flow `recover-password`, and request a code. The backend does not send email, so send the code yourself:

   ```java
   authentication.flows().start("recover-password")
       .compose(flow -> flow.sendCode("anne@example.com"))
       .onSuccess(flow -> flow.getDeliveries().forEach(delivery ->
           mail.send(delivery.getRecipient(), delivery.getCode())));
   ```

   When no account has this address, there are no deliveries. Show the same page in both cases, so that nobody can find
   out which addresses have an account.

2. Pass the code that the person entered to `flow.code(code)`.

3. Pass their new password to `flow.newPassword(password)`. This ends all sessions of the account.

## Related

- [Build an account settings page](../examples/build-an-account-settings-page.md)
