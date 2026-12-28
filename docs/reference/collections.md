# Collections

This page lists the types of fields, the options, and the rules of a collection. To create one, refer to [Create
collections](../how-to/create-collections.md).

A collection is defined in one of two ways:

- **From fields**: You create a `Collection` object and add its fields. The records are JSON objects.
- **From a message**: You write a message in a proto file, with the options in
  [options.proto](../../proto/cloudeko/backend/v1/options.proto). The records are messages of this type.

The name of a collection is unique in the installation, across all services.

## Fields

The name of a collection or of a field has at most 63 characters. It consists of lower-case letters, digits, and
underscores, and starts with a letter. The following table lists the types of fields:

| Class           | Value in a record                                       | Settings                                                                |
| --------------- | ------------------------------------------------------- | ----------------------------------------------------------------------- |
| `TextField`     | A string                                                | `setMax`: The maximum number of characters. Required for a field in an index |
| `NumberField`   | A number                                                | `setInteger`: Allows only whole numbers. `setMin` and `setMax`: The smallest and the largest number |
| `BooleanField`  | `true` or `false`                                       | None                                                                    |
| `TimeField`     | A string such as `2026-12-25T10:15:30Z`                 | `setNowOnCreate` and `setNowOnUpdate`: The backend stores the current time |
| `SelectField`   | One of several strings                                  | The allowed strings, each with at most 100 characters and without quotes or backslashes |
| `RelationField` | The id of a record in another collection of the service | `setCascadeDelete`: Deletes the record together with the other one      |
| `JsonField`     | A JSON object or a JSON array                           | None                                                                    |

With `setRequired(true)`, every record must have a value for the field. An empty string does not count as a value. A
write without a value fails with `INVALID_ARGUMENT`. The backend omits a field without a value from the records that it
returns.

When the record that a relation refers to is deleted, the backend clears the field. If the field is required, it cannot
be cleared, and the other record cannot be deleted. With `setCascadeDelete`, the backend deletes both records.

Every record also has the string `id`, with at most 100 characters, and the string `etag`. The backend generates an `id`
when a new record has none.

A unique index does not compare records that have no value in one of its fields.

## Options

Both kinds of collection have the same options. The following table shows the method of `Collection` and the matching
option of a message:

| Method             | Option         | Description                                                                |
| ------------------ | -------------- | -------------------------------------------------------------------------- |
| `addRule`          | `rule`         | A [rule](#rules), which allows accounts to use the records                 |
| `setParent`        | `parent`       | The collection of the parent, and the field with its id. Every record then needs a parent. It cannot be changed later |
| `addPermission`    | `permissions`  | A permission that the application checks itself, such as `alarms.export`   |
| `addTrigger`       | `triggers`     | The name of a [trigger](../how-to/react-to-writes.md)                      |
| `setExpireField`   | `expire_field` | The time field with the time at which a record expires                     |
| `setType(ACCOUNT)` | `type`         | Makes the records [accounts](../how-to/define-the-accounts.md). It cannot be changed later |

When a record has expired, no call finds it. The backend deletes it about a minute later. A trigger receives this as a
delete without an account. A collection of accounts cannot have an `expire_field`.

## Rules

A rule allows accounts to use one or more actions. The constructor `Rule` lists them, and the option of a message is
`actions`:

| Action   | What an account can do                                                                       |
| -------- | -------------------------------------------------------------------------------------------- |
| `LIST`   | Find the record with a query, a count, or a watch                                            |
| `VIEW`   | Read the record by its id                                                                    |
| `CREATE` | Create the record                                                                            |
| `UPDATE` | Change the record. It must be allowed both before and after the change                       |
| `DELETE` | Delete the record                                                                            |
| `MANAGE` | Change the username, the email address, the password, and the field `disabled` of an account, and end its sessions. Only a collection of accounts can have a rule with this action |

The following table shows the methods of `Rule` and the matching options of a message:

| Method                                      | Options                             | Who the rule allows                     |
| ------------------------------------------- | ----------------------------------- | --------------------------------------- |
| `setPermission("users.get")`                | `permission`                        | Accounts with a role that has this permission on the whole installation |
| `setPermission("alarms.get", "project")`    | `permission`, `field`               | Accounts with such a role on the record that the relation `project` refers to |
| `setPermission("projects.get", "id")`       | `permission`, `field`               | Accounts with such a role on the record itself |
| `setPermission("alarms.get", "site", "sites")` | `permission`, `field`, `collection` | The same as the second row, for a field that is not a relation |
| `setFilter("state = 'active'")`             | `filter`                            | Every account, but only for records that match the filter |
| `setEveryAccount(true)`                     | `every_account`                     | Every account, for every record         |

In a proto file, a rule is written as follows:

```proto
rule: {actions: [LIST, VIEW] permission: "alarms.get" field: "project_id"}
rule: {actions: UPDATE filter: "reporter = {subject}"}
```

A filter uses the language of [AIP-160](https://google.aip.dev/160), such as `state = 'active' AND priority > 2`.
Strings are in single or double quotes. `{subject}` is the id of the account that makes the call.

The following applies to all rules:

- When a rule has a permission and a filter, both must allow the record. When a collection has several rules for the
  same action, one of them is enough.
- Without a rule for an action, only services can use it. A rule without a permission and without a filter must set
  `setEveryAccount(true)`.
- A role on the whole installation applies to every record. A role on a parent applies to everything below it.
- An account cannot have a role on a record that does not exist yet. A rule for `CREATE` with the field `id` therefore
  checks the parent of the record, or the installation when the collection has no parent.
- An upsert requires both `CREATE` and `UPDATE`.
- When the backend deletes a record together with the one that it refers to, it does not check the rules for `DELETE` of
  that record.
- The name of a permission has at most 50 characters.

## Fields of an account

A collection with the type `ACCOUNT` has the following fields without adding them. A message must declare them:

| Field      | Type                            | Description                                                  |
| ---------- | ------------------------------- | ------------------------------------------------------------ |
| `id`       | `string`, at most 63 characters | The id, which tokens and bindings contain                    |
| `username` | `string`, at most 320 characters | A name that the person can sign in with. It is unique, and stored in lower case |
| `email`    | `string`, at most 320 characters | An email address that the person can sign in with. It is unique, and stored in lower case. Codes to recover the password are for this address |
| `disabled` | `bool`                          | Ends the sessions of the account and prevents a sign-in      |

In a message, the columns of `username` and `email` need a length between 1 and 320.

You can add a text field with the name `display_name`. Client applications get it as the name of the person.

## Table of a message

The options of `cloudeko.schema.v1` define the table of a message. The following table shows how they work in a
collection:

| Option                                        | In a collection                                                 |
| --------------------------------------------- | --------------------------------------------------------------- |
| Types, lengths, defaults, `unique`, `index`   | Work as in `cloudeko-schema`                                    |
| `generated`, `rewrite`                        | Work as in `cloudeko-schema`. A write returns the record with the computed values |
| `check`                                       | A write that violates it fails with `INVALID_ARGUMENT`          |
| `trigger` with `assert`                       | A write that violates it fails with `FAILED_PRECONDITION` and the message of the trigger |
| `foreign_key`                                 | Refers to a collection of the same service. A write that violates it fails with `FAILED_PRECONDITION` |
| `on_delete`                                   | The backend deletes or changes the records itself, so triggers and watches receive them |
| `trigger` with `insert`, `update`, or `delete` | Not supported. Use a batch or a trigger of the collection      |
| `schema`, `ignore`, `on_update`               | Not supported                                                   |

The save of a collection with an option that is not supported fails.

The following requirements apply to the fields of a message:

- `id` and `etag` are required strings, and `id` is the only primary key. Only the backend writes `etag`.
- A `google.protobuf.Timestamp` must be between the years 1 and 9999.
- An empty `bytes` field is stored as `NULL`. Make the field `optional` when it can be empty.

A trigger of the table and a trigger of the collection are different things. A trigger of the table runs inside the
database and can reject a write. A trigger of the collection runs code of your service after the write. An `assert` can
read the record that a foreign key refers to, but it does not lock this record. To prevent changes to it, use `require`
in a batch.

## Related

- [Create collections](../how-to/create-collections.md)
- [Collections and permissions](../concepts/collections-and-permissions.md)
