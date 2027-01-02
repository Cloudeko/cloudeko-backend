# React to writes

A program can react to writes with a watch or with a trigger. Use a watch to keep a view up to date while someone is
looking at it. Use a trigger for work that must be done for every write, such as sending an email.

The following table compares both:

|                                | Watch                                  | Trigger                                      |
| ------------------------------ | -------------------------------------- | -------------------------------------------- |
| What it receives first         | All records that match                 | The oldest write that was not processed      |
| Writes while the program is stopped | Are not reported                  | Are stored and processed after the next start |
| Several programs at once       | Each program receives every change     | Each write is processed by one program       |
| Who can use it                 | Accounts and services                  | Services only                                |

## Watch records

Call `watch` on a query, and set a handler:

```java
alarms.query().where("project = {}", project).watch()
    .exceptionHandler(failure -> close())
    .handler(change -> {
      switch (change) {
        case Added(JsonObject alarm) -> show(alarm);
        case Changed(JsonObject alarm) -> show(alarm);
        case Removed(String id) -> hide(id);
      }
    });
```

The watch first reports every record that matches as `Added`, and then each change. It reports `Removed` when a record
was deleted, does not match the query anymore, or can no longer be read by the account.

When the connection is lost, the client starts the watch again and reports what has changed in the meantime. When a
record changes several times while your handler is busy, the watch reports only the last state.

A watch can have at most 10,000 records.

## Run a trigger

1. Add the trigger to the collection, and save it:

   ```java
   backend.collections().save(alarms.addTrigger("publish"));
   ```

   From then on, the backend stores every write until your program has processed it. For a collection from a proto file,
   use the option `triggers: "publish"`.

2. Start the trigger with a function that processes one write. This example publishes a message:

   ```java
   Trigger<JsonObject> trigger = backend.trigger("alarms", "publish");

   trigger.start(event -> switch (event.write()) {
     case Created(JsonObject alarm) -> topic.publish(event.id(), "alarm.raised", alarm);
     case Updated(JsonObject before, JsonObject alarm) -> topic.publish(event.id(), "alarm.changed", alarm);
     case Deleted(JsonObject alarm) -> topic.publish(event.id(), "alarm.cleared", alarm);
   });
   ```

   The function returns a `Future`. The backend deletes the event after this future has succeeded.

3. Stop the trigger before the program ends. The future of `stop` completes when all running functions have finished:

   ```java
   trigger.stop();
   ```

A trigger has the following behavior:

- **Failures**: When the future of the function fails, the function runs again for the same event. The first delay is 1
  s, and it grows up to 5 min. Later writes to the same record wait. Writes to other records do not.
- **Repeated events**: An event can be processed twice, for example when the program stops before the backend has
  deleted the event. The id of the event is the same both times, so your function can recognize it.
- **Removal**: When you save the collection without the trigger, the backend deletes the events that were not processed.

## Related

- [Show a live list](../examples/show-a-live-list.md)
