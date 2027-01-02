# Backend service

The backend has two addresses. The Unix domain socket has the gRPC services of `cloudeko.backend.v1`, and the HTTP
address has the OpenID Connect endpoints. The [proto files](../../proto/cloudeko/backend/v1) describe every call and
every field.

## gRPC services

| Service                 | Operations                                                                          |
| ----------------------- | ----------------------------------------------------------------------------------- |
| `RecordService`         | Connect, read and write records, watch them, and check permissions                  |
| `AccessService`         | Set, list, and delete roles, and create, list, and delete bindings                  |
| `AccountService`        | Manage passwords, sessions, and factors of accounts, and secrets of client applications |
| `AuthenticationService` | Sign people in, and issue tokens                                                    |
| `TriggerService`        | Run triggers                                                                        |
| `CollectionService`     | Save, read, list, and delete collections                                            |

## Tokens

Every call except `GetStatus` and `Connect` sends the header `authorization: Bearer <TOKEN>`. The token decides who
makes the call:

| Token                             | Who makes the call                | What applies                      |
| --------------------------------- | --------------------------------- | --------------------------------- |
| The token that `Connect` returned | The service                       | No restrictions                   |
| An access token                   | The account of the session        | The rules of the collections      |
| A Transaction Token               | The account of the transaction    | The rules of the collections      |

`Disconnect`, `AuthenticationService`, `TriggerService`, and `CollectionService` require the token of a connection. With
the token of an account, they fail with `PERMISSION_DENIED`.

## Records

A record is sent as a `google.protobuf.Any`. For a collection from a message, it contains this message. For a collection
from fields, it contains a `JsonRecord` with the name of the collection and the JSON object.

`WriteRecords` is the only call that writes records. Either all writes of a request are saved, or none.

In a filter, a `*` in a string after `=` or `!=` is a wildcard.

## Roles and bindings

A role has an id and up to 500 permissions. The id consists of letters, digits, hyphens, dots, and underscores. A
permission must be one that a collection uses or declares. A role that has bindings cannot be deleted.

A binding is identified by its role, its account, and its record. Creating one that exists changes nothing. The backend
deletes the bindings of a record or an account together with it.

When an account makes one of these calls, it needs the following permissions:

| Call                              | Permission                                  | Where                        |
| --------------------------------- | ------------------------------------------- | ---------------------------- |
| `GetRole`, `ListRoles`            | `roles.get`                                 | On the installation          |
| `SetRole`                         | `roles.update`, and each permission it adds | On the installation          |
| `DeleteRole`                      | `roles.delete`                              | On the installation          |
| `ListBindings` of a record        | `bindings.get`                              | On the record                |
| `ListBindings` of a role or an account | `bindings.get`                         | On the installation          |
| `CreateBinding`                   | `bindings.create`, and each permission of the role | On the record         |
| `DeleteBinding`                   | `bindings.delete`                           | On the record                |

## HTTP endpoints

| Endpoint                                | Operation                                                        |
| --------------------------------------- | ---------------------------------------------------------------- |
| `GET /.well-known/openid-configuration` | Returns the configuration of the OpenID Connect provider         |
| `GET /oauth2/authorize`, `POST /oauth2/authorize` | Starts a sign-in for a client application              |
| `GET /oauth2/continue`                  | Completes the sign-in in the browser that started it             |
| `POST /oauth2/token`                    | Exchanges a code or a refresh token for tokens                   |
| `POST /oauth2/device_authorization`     | Returns the codes for a sign-in from a command-line tool         |
| `GET /oauth2/device`, `POST /oauth2/device` | Shows the page where a person confirms the code of a command-line tool |
| `GET /oauth2/userinfo`                  | Returns the profile of the account                               |
| `GET /oauth2/jwks`                      | Returns the public keys that verify the tokens                   |
| `GET /callback/<PROVIDER>`              | Sends a browser that returns from an identity provider to the login page |

The only supported response type is `code`, and the only supported code challenge method is `S256`. The tokens of a
client application depend on how the person signs in:

| Token         | Sign-in in the browser                       | Sign-in from a command-line tool                            |
| ------------- | -------------------------------------------- | ----------------------------------------------------------- |
| Access token  | Valid for 1 h, and only at `/oauth2/userinfo` | Valid for 5 min, for the calls of the account and at `/oauth2/userinfo` |
| Refresh token | None                                         | Can be used once, until the session ends                    |
| ID token      | With the scope `openid`                      | With the scope `openid`                                     |

- **Code**: It can be used once, within 60 s. When it is used a second time, someone may have copied it, so the backend
  also revokes the access token of the first use.
- **Device code**: It can be used once, within 15 min. Only a client application with the option `device_sign_in` can
  request one.
- **ID token**: It is signed with RS256, which every OpenID Connect client supports. The backend signs all other tokens
  with ES256. `/oauth2/jwks` returns the keys for both algorithms, and the header `kid` of a token names its key.

## Errors

| Status                | Cause                                                                            |
| --------------------- | -------------------------------------------------------------------------------- |
| `INVALID_ARGUMENT`    | A field, a filter, or a value is not valid. The message contains its name        |
| `UNAUTHENTICATED`     | The call has no token, or the token is not valid anymore                         |
| `PERMISSION_DENIED`   | The account is not allowed to make this call, or a password is wrong             |
| `NOT_FOUND`           | The record does not exist, or the account cannot read it                         |
| `ALREADY_EXISTS`      | Another record has the same id or the same values in a unique index              |
| `ABORTED`             | Someone else has changed the record or the flow. Read it again, and repeat the call |
| `FAILED_PRECONDITION` | A `require`, an `assert`, or a relation is violated                              |
| `OUT_OF_RANGE`        | A number is too large for its field after an addition                            |
| `RESOURCE_EXHAUSTED`  | The call exceeds one of the limits below                                         |
| `UNAVAILABLE`         | The backend is stopping, or the collection has just changed. Repeat the call     |

## Limits

| Limit                                                | Value          |
| ---------------------------------------------------- | -------------- |
| Size of a request                                    | 10 MiB         |
| Writes in a batch                                    | 1,000          |
| Records that a query can update or delete            | 10,000         |
| Records in a watch                                   | 10,000         |
| Records on a page                                    | 1,000          |
| Records that a list can look up for a permission     | 10,000         |
| Permissions of a role                                | 500            |
| Wrong attempts in a flow                             | 5              |
| Idle timeout of a connection                         | 10 s to 24 h   |
| Length of the id of a record                         | 100 characters |
| Length of the id of an account, a role, or a client application | 63 characters |
