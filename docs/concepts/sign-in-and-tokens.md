# Sign-in and tokens

The backend stores the passwords, the passkeys, and the sessions of the accounts, and checks them when a person signs
in. It has no web pages of its own. The application has the login page and tells the backend what the person entered.

## Flows

A flow is a sign-in that is in progress. Signing in can need several steps, such as a password followed by a code from
an authenticator app. The status of the flow says what it needs next:

| Status                | What the person does                                                        |
| --------------------- | --------------------------------------------------------------------------- |
| `NEEDS_FIRST_FACTOR`  | Enters a password, uses a passkey, or signs in at an identity provider      |
| `NEEDS_SECOND_FACTOR` | Enters a code from an authenticator app or a recovery code, or uses a passkey |
| `NEEDS_NEW_PASSWORD`  | Chooses a new password                                                      |
| `NEEDS_NEW_FACTOR`    | Adds a factor, for example by entering the first code from a new authenticator app |
| `COMPLETE`            | Nothing, because the flow is complete                                       |

Flows are also used to change how a person signs in. The following table lists all flows:

| Flow                 | What it does                                                          | Requires a session |
| -------------------- | --------------------------------------------------------------------- | ------------------ |
| `sign-in`            | Signs a person in and creates a session                               | No                 |
| `recover-password`   | Sets a new password after the person has entered a code that the application sent | No      |
| `change-password`    | Sets a new password                                                   | Yes                |
| `add-totp`           | Adds an authenticator app                                             | Yes                |
| `add-passkey`        | Adds a passkey                                                        | Yes                |
| `add-provider`       | Links the account to an account at an identity provider               | Yes                |
| `add-recovery-codes` | Creates recovery codes, which replace the previous ones               | Yes                |

A flow expires 15 min after its start. It also ends after 5 wrong attempts.

An unknown username fails in the same way as a wrong password. Nobody can use the login page to find out which accounts
exist.

### Second factors

An account that has an authenticator app needs a second factor after the password. An account without one signs in with
its password alone, even when it also has a passkey.

A passkey counts as both factors when the device has verified the person, for example with a fingerprint. A sign-in at
an identity provider does not need a second factor. It works only for an account that was linked with the flow
`add-provider`.

### Codes that the application sends

The backend does not send email. When a person recovers their password, the flow returns the code and the email address
to your service, which sends the message.

## Passwords

The backend stores the Argon2id hash of a password, and never the password itself. Each stored hash names its algorithm
and its cost. When a new version of the backend uses other values, the existing passwords still work. After the next
sign-in of a person, the backend replaces their stored hash with one that uses the new values.

A password can expire. A person whose password has expired chooses a different one during the sign-in, and gets a
session only after that.

## Sessions

A complete sign-in creates a session. It ends 30 days after the sign-in, or earlier when its tokens are not refreshed
for 7 days. It also ends in the following cases:

- The person signs out.
- An administrator ends the session or disables the account.
- The person changes or recovers their password, which ends all sessions of the account.
- A refresh token is used a second time. This means that someone has copied the token.

The backend stores where a session is used, so that people can recognize their sessions in a list:

| Detail         | Where it comes from                                                                     |
| -------------- | --------------------------------------------------------------------------------------- |
| IP address     | The application sends it with the sign-in and with each refresh                         |
| User agent     | The application sends it with the sign-in and with each refresh                         |
| Last seen      | The backend sets it when the tokens are refreshed, at most once a minute                |
| Client application | The backend sets it when the person signed in from a command-line tool or a similar program |

The address and the user agent are optional. The backend deletes all details when the session ends, so they are not a
history of the sign-ins.

## Tokens

The following table lists the tokens that the backend issues:

| Token             | Lifetime               | Purpose                                                                 |
| ----------------- | ---------------------- | ----------------------------------------------------------------------- |
| Access token      | 5 min                  | Identifies the account in the calls from the browser to the application |
| Refresh token     | Until the session ends | Is exchanged for new tokens. It can be used once                        |
| Transaction Token | 5 min                  | Identifies the account in the calls and events between services         |
| Service token     | 5 min                  | Identifies a service in a call or an event that no request caused. It gives no access to records |

### Transaction Tokens

An access token can be used by anyone who has it, so it should not be sent from service to service. The first service
that receives a request exchanges the access token for a Transaction Token. All other calls and events of this request
then contain the Transaction Token.

It is a signed JSON Web Token (JWT) with the type `txntoken+jwt`. It contains the account, the id of the transaction,
and details about the request, such as the IP address of the browser. Its format follows the IETF draft [Transaction
Tokens](https://datatracker.ietf.org/doc/draft-ietf-oauth-transaction-tokens/).

- **Verification**: A service verifies the token with the public keys at `<ISSUER>/oauth2/jwks`. The audience of the
  token is the issuer.
- **Renewal**: A service that processes an event later can exchange the expired token for a new one with the same
  account and transaction. This fails when the session has ended, or when the transaction began more than 24 h ago.
- **End of a session**: The backend checks the signature and the lifetime of the token, but not the session. After the
  session has ended, a token that was issued before is therefore valid for up to 5 min.

## Other applications

The backend is an OpenID Connect provider. People can use their account to sign in to another application, such as
Grafana. The application sends the browser to the backend and gets an ID token and an access token in return. This
access token only gives access to the profile of the person, not to any records.

### Command-line tools

A command-line tool often runs on a server without a browser. The tool shows a link with a code, and the person opens it
on another device, such as their laptop. After they have signed in there, the tool gets an access token, a refresh
token, and an ID token.

These tokens belong to a session of their own. The session is not connected to the browser, so ending one of them does
not end the other. The access token gives access to everything that the account can access, in the same way as the
access token of your own application. Only a client application with the option `device_sign_in` can sign people in like
this.

## Related

- [Build a login page](../how-to/build-a-login-page.md)
- [Sign in to another application](../how-to/sign-in-to-another-application.md)
- [Sign in from a command-line tool](../how-to/sign-in-from-a-command-line-tool.md)
