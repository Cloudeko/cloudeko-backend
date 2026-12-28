package dev.cloudeko.backend.examples;

import dev.cloudeko.backend.client.Backend;
import dev.cloudeko.backend.client.BackendConnection;
import dev.cloudeko.backend.client.Collection;
import dev.cloudeko.backend.client.NumberField;
import dev.cloudeko.backend.client.RelationField;
import dev.cloudeko.backend.client.Rule;
import dev.cloudeko.backend.client.Rule.Action;
import dev.cloudeko.backend.client.SelectField;
import dev.cloudeko.backend.client.TextField;
import dev.cloudeko.backend.examples.v1.Alarm;
import dev.cloudeko.backend.examples.v1.Project;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.List;

public class CollectionExamples {

  private final BackendConnection connection;

  public CollectionExamples(BackendConnection connection) {
    this.connection = connection;
  }

  public Future<Void> saveCollections() {
    Collection sites = new Collection("sites")
        .addField(new TextField("name").setRequired(true).setMax(200))
        .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("sites.get", "id"))
        .addRule(new Rule(Action.UPDATE).setPermission("sites.update", "id"));
    Collection pumps = new Collection("pumps")
        .addField(new TextField("name").setRequired(true).setMax(200))
        .addField(new RelationField("site", "sites").setRequired(true).setCascadeDelete(true))
        .addField(new SelectField("state", "running", "stopped").setRequired(true))
        .addField(new NumberField("pressure").setMin(0))
        .addUniqueIndex("site", "name")
        .addRule(new Rule(Action.LIST, Action.VIEW).setPermission("pumps.get", "site"))
        .addRule(new Rule(Action.UPDATE).setPermission("pumps.update", "site").setFilter("state = 'stopped'"));
    return connection.asService().collections().save(sites, pumps);
  }

  public Future<Void> saveMessages() {
    return connection.asService().collections().save(Project.getDefaultInstance(), Alarm.getDefaultInstance());
  }

  public Future<JsonObject> addPump(String site, String name) {
    JsonObject pump = new JsonObject().put("site", site).put("name", name).put("state", "stopped");
    return connection.asService().collection("pumps").create(pump).save();
  }

  public Future<List<JsonObject>> listRunningPumps(String token) {
    Backend backend = connection.asSubject(token);
    return backend.collection("pumps").query().where("state = {}", "running").orderBy("name").page(50, "").map(
        page -> page.records());
  }

  public Future<JsonObject> stopPump(String token, String id) {
    return connection.asSubject(token).collection("pumps").record(id).update().set("state", "stopped").save();
  }
}
