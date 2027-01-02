# Sign in from a command-line tool

People can sign in to a command-line tool of your application, even on a server without a browser. The tool shows a
link:

```
$ plant login
Open https://auth.example.com/oauth2/device?user_code=WDJB-MJHT
The page must show the code WDJB-MJHT.
```

The person opens the link on any device, such as their laptop, and signs in there on your login page. The tool then gets
its own tokens. They do not have to be copied to the terminal.

The backend implements the OAuth 2.0 Device Authorization Grant ([RFC 8628](https://www.rfc-editor.org/rfc/rfc8628)).
Many OAuth libraries support it, so you might not have to send the following requests yourself.

## Prepare the backend

1. Make the HTTP address of the backend available, and extend your login page. Both steps are described in
   [Sign in to another application](sign-in-to-another-application.md).

2. Create a client application for the tool:

   ```java
   own.clientApplications().create(ClientApplication.newBuilder().setId("plant").setDisplayName("Plant command line")
       .setPublic(true).setDeviceSignIn(true).addScopes("openid").build()).save();
   ```

   The tool is public because a program that people install cannot keep a secret.

   **Caution:** The tokens of the tool give access to everything that the account can access. Use
   `setDeviceSignIn(true)` only for your own programs.

## Sign in

1. Request the codes:

   ```sh
   curl https://auth.example.com/oauth2/device_authorization -d client_id=plant -d scope=openid
   ```

   ```json
   {
     "device_code": "Vb6cYy0nTqk...",
     "user_code": "WDJB-MJHT",
     "verification_uri": "https://auth.example.com/oauth2/device",
     "verification_uri_complete": "https://auth.example.com/oauth2/device?user_code=WDJB-MJHT",
     "expires_in": 900,
     "interval": 5
   }
   ```

2. Show the link in `verification_uri_complete` and the code in `user_code`. Do not show the device code, because anyone
   who has it can get the tokens.

3. Request the tokens every 5 s, which is the value of `interval`:

   ```sh
   curl https://auth.example.com/oauth2/token -d client_id=plant -d device_code=Vb6cYy0nTqk... \
       -d grant_type=urn:ietf:params:oauth:grant-type:device_code
   ```

   Until the person has signed in, the request fails. The field `error` of the response says what to do:

   | Error                   | What to do                                      |
   | ----------------------- | ----------------------------------------------- |
   | `authorization_pending` | Wait, and repeat the request                    |
   | `expired_token`         | Request new codes, because 15 min have passed   |
   | Any other error         | Stop, and show the field `error_description`    |

   After the sign-in, the response contains the tokens:

   ```json
   {
     "access_token": "...",
     "token_type": "Bearer",
     "expires_in": 299,
     "refresh_token": "...",
     "scope": "openid",
     "id_token": "..."
   }
   ```

4. Store the refresh token in a file that only the person can read.

## Call your application

Send the access token to your application in the header `Authorization: Bearer <TOKEN>`. Your application uses it like
the access token of a browser, for example with `connection.asSubject(accessToken)`.

The access token expires after 5 min. Exchange the refresh token for new tokens before that:

```sh
curl https://auth.example.com/oauth2/token -d client_id=plant -d grant_type=refresh_token -d refresh_token=...
```

A refresh token can be used once, so store the new one. The error `invalid_grant` means that the session has ended. The
person must then sign in again.

## What the person sees

1. The link opens a page of the backend, which shows the name of the client application and the code.
2. After the person has confirmed the code, the browser opens your login page. They must always sign in, even when the
   browser is already signed in.
3. When the flow is complete, your login page sends the browser to the redirect URL of the flow. The backend then shows
   that the person can go back to their device.

**Caution:** An attacker can request a code for their own terminal and send the link to someone else. If this person
signs in, the attacker gets access to their account. Tell people to continue only when their own terminal shows the same
code.

## End the session

The session is in the list of the sessions of the account. `getClient()` returns the ID of the client application, and
the user agent is the one that the tool sends:

```java
users.record("anne").sessions().list().onSuccess(sessions -> sessions.stream()
    .filter(session -> session.getClient().equals("plant"))
    .forEach(session -> users.record("anne").session(session.getId()).end()));
```
