# Show a live list

In this example, a page shows the active alarms and updates them when something changes. The server watches the records
and sends every change to the browser as a server-sent event.

## Send the changes from the server

1. Add a route with [Vert.x Web](https://vertx.io/docs/vertx-web/java/). It responds with the status `401` when the
   person is not signed in:

   ```java
   router.get("/alarms/live").handler(request -> {
     Backend person = connection.asSubject(getAccessToken(request));

     person.getSubject()
         .onSuccess(_ -> sendAlarms(person, request.response()))
         .onFailure(_ -> request.fail(401));
   });
   ```

   `getAccessToken` is a method of your application that returns the access token of the person, for example from a
   cookie.

2. Watch the alarms, and write each change to the response:

   ```java
   void sendAlarms(Backend person, HttpServerResponse response) {
     Watch<JsonObject> watch = person.collection("alarms").query()
         .where("state = 'active'").watch();

     response.setChunked(true)
         .putHeader("Content-Type", "text/event-stream")
         .writeHead();
     response.closeHandler(_ -> watch.close());
     watch.exceptionHandler(_ -> response.end());
     watch.handler(change -> {
       response.write(switch (change) {
         case RecordChange.Added(JsonObject alarm) ->
             "event: show\ndata: " + alarm.encode() + "\n\n";
         case RecordChange.Changed(JsonObject alarm) ->
             "event: show\ndata: " + alarm.encode() + "\n\n";
         case RecordChange.Removed(String id) ->
             "event: remove\ndata: " + id + "\n\n";
       });
       if (response.writeQueueFull()) {
         watch.pause();
         response.drainHandler(_ -> watch.resume());
       }
     });
   }
   ```

   The watch reports only the alarms that this person can read.

While the browser reads slowly, the watch is paused. It then reports only the last state of each alarm, so a slow
connection does not fill the memory of your server.

## Show the changes in the browser

The browser connects with an `EventSource`:

```js
const alarms = new Map();
const events = new EventSource("/alarms/live");

events.addEventListener("open", () => alarms.clear());
events.addEventListener("show", (event) => {
  const alarm = JSON.parse(event.data);
  alarms.set(alarm.id, alarm);
  render(alarms);
});
events.addEventListener("remove", (event) => {
  alarms.delete(event.data);
  render(alarms);
});
```

When the connection is lost, the `EventSource` connects again, and the server sends all active alarms again. The page
therefore clears its list in the `open` event.

## Sign the person out

When the session of the person ends, for example because an administrator disabled the account, the watch fails and the
server ends the response. The `EventSource` connects again and gets the status `401`. It then stops, and the page can
open the login page:

```js
events.addEventListener("error", () => {
  if (events.readyState === EventSource.CLOSED) {
    location.href = "/login";
  }
});
```

## Related

- [React to writes](../how-to/react-to-writes.md)
