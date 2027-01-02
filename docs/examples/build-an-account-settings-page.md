# Build an account settings page

On this page, people change their own profile, their password, and the ways they sign in. They also see where they are
signed in.

The example uses the collection `users` from [Define the accounts](../how-to/define-the-accounts.md). Its last rule
allows people to read and update their own account.

## Show and change the profile

`getSubject` returns the id of the person who is signed in. Use this id, and never one from the request:

```java
Backend person = connection.asSubject(accessToken);

person.getSubject().onSuccess(subject -> {
  AccountReference<JsonObject> account =
      person.accounts("users").record(subject.getAccount());

  account.get().onSuccess(profile -> show(profile));
  account.update().set("phone", phone).save();
});
```

People cannot change their own username or email address with this call, because this requires the permission
`users.manage`.

## Change the password

Start the flow `change-password` with the access token of the person. The person enters the old password first:

```java
authentication.flows().start("change-password", accessToken)
    .compose(flow -> flow.password(oldPassword))
    .compose(flow -> flow.newPassword(newPassword))
    .onSuccess(_ -> redirect("/login"));
```

This ends all sessions of the account, including the current one. Send the person to the login page afterward.

## Add an authenticator app or a passkey

1. Start the flow `add-totp` or `add-passkey`, and keep its id:

   ```java
   authentication.flows().start("add-totp", accessToken)
       .onSuccess(flow -> showQrCode(
           flow.getId(), flow.getChallenges().getFirst().getTotpUri()));
   ```

   For a passkey, pass `getPasskeyOptions()` to `navigator.credentials.create()` in the browser.

2. Continue the flow with the code from the app, or with the credential that the browser returned:

   ```java
   authentication.flow(id).get(accessToken)
       .compose(flow -> flow.totp(code));
   authentication.flow(id).get(accessToken)
       .compose(flow -> flow.passkey(credential));
   ```

When a person has added an authenticator app, start the flow `add-recovery-codes`. `getRecoveryCodes()` returns the
codes, with which the person can sign in after they have lost their phone. Show the codes once, because the backend
cannot return them again.

## Show where the person is signed in

The list of sessions requires the permission `users.manage`, so the person cannot read it. Your server reads it as the
service, for the id that `getSubject` returned:

```java
person.getSubject().compose(subject -> own.accounts("users")
    .record(subject.getAccount()).sessions().list()
    .onSuccess(sessions -> sessions.forEach(session -> show(
        session.getDevice().getUserAgent(),
        session.getDevice().getAddress(),
        session.getLastSeenTime(),
        session.getId().equals(subject.getSession())))));
```

The last argument is `true` for the session that the person is using, so that you can mark it. The address and the user
agent are only present when your login page [sends
them](../how-to/build-a-login-page.md#show-where-a-person-is-signed-in).

To sign the person out on another device, end its session in the same way:

```java
person.getSubject().compose(subject -> own.accounts("users")
    .record(subject.getAccount()).session(sessionId).end());
```

This call only ends sessions of this account. For the id of any other session, it returns `false`.

> [!WARNING]
> `own` can do everything, so the backend does not check who makes these calls. Always take the id of the account from
> `getSubject`.

## Related

- [Sign-in and tokens](../concepts/sign-in-and-tokens.md)
- [Build a login page](../how-to/build-a-login-page.md)
