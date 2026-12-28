package dev.cloudeko.backend.examples;

import dev.cloudeko.backend.client.Backend;
import dev.cloudeko.backend.client.BackendConnection;
import dev.cloudeko.backend.client.RecordChange.Added;
import dev.cloudeko.backend.client.RecordChange.Changed;
import dev.cloudeko.backend.client.RecordChange.Removed;
import dev.cloudeko.backend.client.RecordPage;
import dev.cloudeko.backend.client.RecordQuery;
import dev.cloudeko.backend.client.RecordWrite.Created;
import dev.cloudeko.backend.client.RecordWrite.Deleted;
import dev.cloudeko.backend.client.RecordWrite.Updated;
import dev.cloudeko.backend.client.Watch;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.AlarmTransition;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.time.Duration;
import java.util.List;

public class AlarmExamples {

  private final BackendConnection connection;

  public AlarmExamples(BackendConnection connection) {
    this.connection = connection;
  }

  public Future<RecordPage<Alarm>> listActive(String token, String project, String pageToken) {
    return connection.asSubject(token).collection(Alarm.getDefaultInstance()).query()
        .where("project_id = {} AND state = {}", project, Alarm.State.ACTIVE)
        .orderBy("create_time desc")
        .page(50, pageToken);
  }

  public Future<Long> count(String token, String project, List<Alarm.State> states) {
    RecordQuery<Alarm> query = connection.asSubject(token).collection(Alarm.getDefaultInstance()).query()
        .where(Filter.eq("project_id", project));
    return (states.isEmpty() ? query : query.where(Filter.in("state", states))).count();
  }

  public Future<Alarm> acknowledge(String token, String id) {
    return connection.asSubject(token).collection(Alarm.getDefaultInstance()).record(id).update()
        .set("state", Alarm.State.ACKNOWLEDGED)
        .string("acknowledged_by").setSubject()
        .time("acknowledge_time").setNow()
        .save();
  }

  public Future<Long> countAgain(String project, String signal) {
    return connection.asService().collection(Alarm.getDefaultInstance()).query()
        .where("project_id = {} AND signal = {}", project, signal)
        .update()
        .number("occurrence_count").increment(1)
        .save();
  }

  public Future<AlarmTransition> keepForAnotherWeek(String id) {
    return connection.asService().collection(AlarmTransition.getDefaultInstance()).record(id).update()
        .time("expire_time").setNowPlus(Duration.ofDays(7))
        .save();
  }

  public Future<Boolean> raise(String project, String signal) {
    Alarm alarm = Alarm.newBuilder().setProjectId(project).setSignal(signal).setState(Alarm.State.ACTIVE).build();
    return connection.asService().collection(Alarm.getDefaultInstance()).createIfAbsent(alarm).save()
        .map(createdAlarm -> createdAlarm != null);
  }

  public Future<Void> clear(Alarm alarm, Duration retention) {
    Backend backend = connection.asService();
    AlarmTransition transition = AlarmTransition.newBuilder()
        .setProjectId(alarm.getProjectId())
        .setAlarm(alarm.getId())
        .setState(Alarm.State.CLEARED)
        .build();
    return backend.batch()
        .delete(backend.collection(Alarm.getDefaultInstance()), alarm)
        .add(backend.collection(AlarmTransition.getDefaultInstance()).create(transition)
            .time("expire_time").setNowPlus(retention))
        .send()
        .mapEmpty();
  }

  public Future<Void> publishChanges(AlarmTopic topic) {
    return connection.asService().trigger(Alarm.getDefaultInstance(), "publish")
        .start(event -> switch (event.write()) {
          case Created(Alarm alarm) -> topic.publish(event.id(), "alarm.raised", alarm);
          case Updated(Alarm before, Alarm alarm) when before.getState() != alarm.getState() ->
            topic.publish(event.id(), "alarm.changed", alarm);
          case Updated<Alarm> _ -> Future.succeededFuture();
          case Deleted(Alarm alarm) -> topic.publish(event.id(), "alarm.cleared", alarm);
        });
  }

  public Future<Boolean> canExport(String token, String project) {
    return connection.asSubject(token).collection(Project.getDefaultInstance()).record(project).access()
        .hasPermission("alarms.export");
  }

  public Watch<Alarm> show(String token, String project, AlarmPage page) {
    return connection.asSubject(token).collection(Alarm.getDefaultInstance()).query()
        .where("project_id = {}", project)
        .watch()
        .handler(change -> {
          switch (change) {
            case Added(Alarm alarm) -> page.put(alarm);
            case Changed(Alarm alarm) -> page.put(alarm);
            case Removed(String id) -> page.remove(id);
          }
        });
  }

  public interface AlarmTopic {

    Future<Void> publish(String id, String type, Alarm alarm);
  }

  public interface AlarmPage {

    void put(Alarm alarm);

    void remove(String id);
  }
}
