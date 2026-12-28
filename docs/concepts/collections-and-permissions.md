# Collections and permissions

A collection is a set of records with the same fields, such as the alarms of an application. A service creates its
collections while the backend runs, and the backend stores each one in a table of its database. The records are either
JSON objects or messages from a proto file.

## Records

Every record has two string fields that the backend manages:

- **`id`**: Identifies the record in its collection. The backend generates one when a new record has none.
- **`etag`**: Changes with every write. When a write contains an `etag` that is not the current one, someone else has
  changed the record in the meantime. The write then fails with `ABORTED`, so that it does not overwrite their change.

A batch makes several writes together. Either all of them are saved, or none. The writes can belong to different
collections, including the accounts.

## Services and subjects

A service connects to the backend through a Unix domain socket and gets a token. Every call sends a token, which decides
who makes the call. The following table shows the two possibilities:

| Who makes the call | Token                                             | What the call can do                             |
| ------------------ | ------------------------------------------------- | ------------------------------------------------ |
| A service          | The token of its connection                       | Everything                                       |
| A subject          | An access token or a Transaction Token of an account | What the rules of the collections allow this account to do |

Act as a subject when you process the request of a person. The backend then checks the permissions of that person. Act
as the service for work that no person requested, such as a cleanup at night.

In the Java client, `asSubject(token)` and `asService()` make this choice. A call without a valid token fails with
`UNAUTHENTICATED`.

The backend trusts every program that can open its socket. Rules and roles apply to people, not to programs.

## Rules

A rule allows accounts to use one or more actions on the records of a collection. The actions are list, view, create,
update, and delete. A collection of accounts also has the action manage. The following table shows typical rules:

| Rule                                                              | Who can list the records                                    |
| ----------------------------------------------------------------- | ----------------------------------------------------------- |
| `new Rule(Action.LIST).setFilter("owner = {subject}")`            | The account whose id is in the field `owner`                |
| `new Rule(Action.LIST).setPermission("alarms.get", "project")`    | Accounts with a role that has this permission on the project of the record |
| `new Rule(Action.LIST).setPermission("projects.get", "id")`       | Accounts with such a role on the record itself              |
| `new Rule(Action.LIST).setPermission("users.get")`                | Accounts with such a role on the whole installation         |
| `new Rule(Action.LIST).setEveryAccount(true)`                     | Every account                                               |
| No rule                                                           | No account, only services                                   |

When a rule has both a permission and a filter, both must allow the record. When a collection has several rules for the
same action, it is enough that one of them allows the record.

A filter is written in the language of [AIP-160](https://google.aip.dev/160), which queries also use. In a rule,
`{subject}` is the id of the account that makes the call.

The backend applies the rules in two ways:

- **To a list**: The rules become part of the database query. The account gets only the records that they allow, and
  pages and counts are correct. Nothing in the response shows that there are other records.
- **To a single record**: The call fails with `PERMISSION_DENIED` when the account does not have the permission that the
  rules require. When the record does not match the filter of a rule, a read fails with `NOT_FOUND`.

## Permissions, roles, and bindings

Three terms describe what an account can do:

- **Permission**: A name for something that an account can do, such as `alarms.update`. You choose these names when you
  write the rules. A collection can also declare permissions that no rule uses, such as `alarms.export`. The application
  checks these itself.
- **Role**: A set of permissions, such as `shift-supervisor`. An administrator can create roles while the backend runs.
- **Binding**: Grants a role to an account, either on one record or on the whole installation.

A role on a record also applies to everything that belongs to this record. For example, the rule
`setPermission("alarms.get", "project")` checks the permission on the project of an alarm, so a role on a project applies
to all of its alarms. Records can also have a parent, such as a folder that contains projects. A role on the folder then
applies to its projects and their alarms.

A role can only be granted on a record when a rule checks a permission on records of its collection. The rule above
makes this possible for projects, but not for single alarms.

People can only grant what they have. When an account creates a binding, it needs every permission of the role. When it
changes a role, it needs every permission that it adds.

Roles and bindings are not records. They are stored in OpenFGA, which is part of the backend, and OpenFGA decides every
permission. They therefore have no fields of your own, and they cannot be part of a batch. A change to a role or a
binding applies to the next call.

The accounts are records in a collection of your application, so you choose their fields. To do this, refer to [Define
the accounts](../how-to/define-the-accounts.md).

## Database schemas

The backend has its own tables in the default schema of the database. The collections of each service are in a separate
schema, which has the name of the service. Two database systems are different:

- **MariaDB**: A schema is a database, so the collections are in the database `<DATABASE>_<SERVICE>`.
- **SQLite**: There are no schemas, so the name of the service is part of the name of each table.

## Related

- [Create collections](../how-to/create-collections.md)
- [Collections](../reference/collections.md)
- [Sign-in and tokens](sign-in-and-tokens.md)
