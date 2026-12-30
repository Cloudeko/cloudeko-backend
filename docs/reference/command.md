# Command

The command starts the backend:

```sh
cloudeko-backend <DATA_DIR> <SOCKET> [<SETTINGS_FILE>]
```

It runs until it receives `SIGINT` or `SIGTERM`. A second signal ends it immediately, without waiting for running calls.

| Argument          | Description                                                                        |
| ----------------- | ---------------------------------------------------------------------------------- |
| `<DATA_DIR>`      | The data folder, which has the root key and the SQLite files. The backend creates it when it does not exist |
| `<SOCKET>`        | The path of the Unix domain socket. Its folder must exist. Every program that can open the socket has full access |
| `<SETTINGS_FILE>` | The path of the settings file, which contains a JSON object. It is optional, because every setting can also be an [environment variable](#environment-variables) |

## Settings

All settings are required, except `identity.providers` and the credentials for SQLite. A setting can be in the settings
file or in an environment variable.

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

### Environment variables

Every setting has an environment variable. Its name starts with `CLOUDEKO_BACKEND_`, followed by the path of the setting
in upper case, with underscores between the words:

| Setting                             | Environment variable                                   |
| ----------------------------------- | ------------------------------------------------------ |
| `database.password`                 | `CLOUDEKO_BACKEND_DATABASE_PASSWORD`                   |
| `listen`                            | `CLOUDEKO_BACKEND_LISTEN`                              |
| `identity.loginUrl`                 | `CLOUDEKO_BACKEND_IDENTITY_LOGIN_URL`                  |
| `identity.relyingParty.origins`     | `CLOUDEKO_BACKEND_IDENTITY_RELYING_PARTY_ORIGINS`      |
| `identity.providers`, the setting `clientSecret` of the first provider | `CLOUDEKO_BACKEND_IDENTITY_PROVIDERS_0_CLIENT_SECRET` |

The variables work as follows:

- **Priority**: When a setting is in the file and in a variable, the backend uses the variable. You can therefore keep
  the passwords out of the file.
- **Identity providers**: The number in the name is the position of the provider in the list, which starts at 0. A
  variable can add a setting to a provider of the file, or add another provider at the end of the list.
- **Lists**: The values of `origins` and `scopes` are separated by commas.
- **Empty variables**: A variable without a value is ignored.
- **Unknown variables**: The backend does not start when a variable with this prefix has the name of no setting. The
  error contains the name of the variable, but not its value.

This example starts the backend without a settings file:

```sh
export CLOUDEKO_BACKEND_DATABASE_URL=sqlite:backend.db
export CLOUDEKO_BACKEND_LISTEN=127.0.0.1:9110
export CLOUDEKO_BACKEND_IDENTITY_ISSUER=http://localhost:9110
export CLOUDEKO_BACKEND_IDENTITY_LOGIN_URL=http://localhost:8080/login
export CLOUDEKO_BACKEND_IDENTITY_RELYING_PARTY_ID=localhost
export CLOUDEKO_BACKEND_IDENTITY_RELYING_PARTY_NAME=Plant
export CLOUDEKO_BACKEND_IDENTITY_RELYING_PARTY_ORIGINS=http://localhost:8080

cloudeko-backend /var/lib/cloudeko/backend /var/lib/cloudeko/backend/backend.sock
```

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
