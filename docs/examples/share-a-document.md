# Share a document

In this example, each document belongs to the person who created it. The owner can share it with other people, who can
then read it or also change it.

## Define the documents and the roles

1. Save a collection whose rules check the permissions on the document itself, which is the field `id`:

   ```java
   own.collections().save(new Collection("documents")
       .addField(new TextField("title").setRequired(true).setMax(200))
       .addField(new TextField("text"))
       .addRule(new Rule(Action.CREATE).setEveryAccount(true))
       .addRule(new Rule(Action.LIST, Action.VIEW)
           .setPermission("documents.get", "id"))
       .addRule(new Rule(Action.UPDATE)
           .setPermission("documents.update", "id"))
       .addRule(new Rule(Action.DELETE)
           .setPermission("documents.delete", "id")));
   ```

2. Create a role for each way to share a document:

   ```java
   own.role("viewer").setPermissions("documents.get");
   own.role("editor").setPermissions("documents.get", "documents.update");
   own.role("owner").setPermissions(
       "documents.get", "documents.update", "documents.delete",
       "bindings.get", "bindings.create", "bindings.delete");
   ```

   The permissions for bindings allow the owner to share the document.

## Create a document

Create the document for the person, and then make them its owner. Only the service can create the first binding, because
nobody has a role on a new document:

```java
Backend person = connection.asSubject(accessToken);

person.getSubject().compose(subject -> person.collection("documents")
    .create(new JsonObject().put("title", "Handover")).save()
    .compose(document -> own.collection("documents")
        .record(document.getString("id")).access()
        .binding("owner", subject.getAccount()).create()));
```

## Share the document

People usually enter an email address, but a binding needs the id of the account. Find the account as the service,
because most people cannot read other accounts. Then create the binding as the owner, so that the backend checks that
they can share the document:

```java
Access access = person.collection("documents").record(documentId).access();

own.accounts("users").query()
    .where("email = {}", email.toLowerCase(Locale.ROOT)).first()
    .compose(account -> account == null
        ? Future.failedFuture("No account has this email address.")
        : access.binding("viewer", account.getString("id")).create());
```

From the next call, the other person finds the document in their list:

```java
other.collection("documents").query().orderBy("title").page(50, "");
```

## Show who can open the document

List the bindings of the document. Each one has a role and the id of an account:

```java
access.bindings().list().onSuccess(bindings -> bindings.forEach(binding ->
    show(binding.getAccount(), binding.getRole())));
```

To stop sharing the document with someone, delete their binding:

```java
access.binding("viewer", accountId).delete();
```

The backend also deletes the binding of the last owner. Prevent this in your application, because nobody can share the
document afterward.

## Show only the buttons that work

Request the permissions of the person on the document, and hide what they cannot do:

```java
access.permissions().list().onSuccess(permissions -> {
  showEditButton(permissions.contains("documents.update"));
  showShareButton(permissions.contains("bindings.create"));
});
```

The backend checks every call again, so a hidden button is not what protects the document.

## Related

- [Collections and permissions](../concepts/collections-and-permissions.md)
- [Build a role editor](build-a-role-editor.md)
