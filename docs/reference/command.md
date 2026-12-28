# Command

The command starts the backend:

```sh
cloudeko-backend <DATA_DIR> <SOCKET> <SETTINGS_FILE>
```

It runs until it receives `SIGINT` or `SIGTERM`. A second signal ends it immediately, without waiting for running calls.

| Argument          | Description                                                                        |
| ----------------- | ---------------------------------------------------------------------------------- |
| `<DATA_DIR>`      | The data folder, which has the root key and the SQLite files. The backend creates it when it does not exist |
| `<SOCKET>`        | The path of the Unix domain socket. Its folder must exist. Every program that can open the socket has full access |
| `<SETTINGS_FILE>` | The path of the settings file, which contains a JSON object                        |

## Settings

All settings are required, except `identity.providers` and the credentials for SQLite.

| Setting         | Description                                                                             |
| --------------- | --------------------------------------------------------------------------------------- |
| `database.url`  | The URL of the database: `postgresql://`, `mariadb://`, or `sqlserver://` with the host and the name of the database, or `sqlite:<FILE>` for a file in the data folder |
| `database.user`, `database.password` | The credentials for the database. They must not be set for SQLite  |
| `listen`        | The host and the port for HTTP, such as `127.0.0.1:9110`                                |
| `identity`      | How people sign in, and who issues their tokens                                         |

### Identity

The object `identity` has the following settings:

| Setting                | Description                                                                      |
| ---------------------- | -------------------------------------------------------------------------------- |
| `issuer`               | The public URL of the HTTP address, such as `https://auth.example.com`           |
| `loginUrl`             | The URL of the login page of your application                                    |
| `relyingParty.id`      | The domain that passkeys belong to, such as `example.com`                        |
| `relyingParty.name`    | The name that the browser shows when someone adds a passkey                      |
| `relyingParty.origins` | The origins of the pages that use passkeys                                       |
| `providers`            | A list of the identity providers that people can sign in with                    |

`issuer` and `loginUrl` must be `https` URLs. Only `localhost` and `127.0.0.1` can use `http`.

Each identity provider has the following settings. All of them are required, except `scopes`:

| Setting            | Description                                                                          |
| ------------------ | ------------------------------------------------------------------------------------ |
| `name`             | The name, which is part of the callback URL, such as `google`                        |
| `clientId`, `clientSecret` | The credentials that the identity provider issued                            |
| `authorizationUrl` | The URL where people sign in, such as `https://accounts.google.com/o/oauth2/v2/auth` |
| `tokenUrl`         | The URL where the backend exchanges a code for tokens                                |
| `userInfoUrl`      | The URL where the backend reads who has signed in                                    |
| `scopes`           | The scopes that the backend requests, such as `openid` and `email`                   |

## Files

- **Root key**: The file `root-key.json` in the data folder encrypts the secrets in the database, such as the signing
  keys. Back it up together with the database. The backend does not start with a different root key.
- **Socket**: The backend deletes an existing file at this path when it starts, and deletes the socket when it stops.

## Database connections

The backend opens up to 48 connections to a database server.

Run only one backend for each database. When two of them use the same database, their watches and triggers do not
receive the writes of the other one.

## Exit codes

| Code                                | Meaning                                                           |
| ----------------------------------- | ----------------------------------------------------------------- |
| `0`                                 | The backend stopped after a signal                                |
| `1`                                 | The backend could not start. The standard error stream has the message |
| `2`                                 | The arguments or the settings are not valid                       |
| `128` plus the number of the signal | The backend received a second signal while it was stopping        |
