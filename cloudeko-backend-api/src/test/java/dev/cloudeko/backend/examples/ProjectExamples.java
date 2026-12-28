package dev.cloudeko.backend.examples;

import dev.cloudeko.backend.api.v1.Binding;

import dev.cloudeko.backend.client.Backend;
import dev.cloudeko.backend.client.BackendConnection;
import dev.cloudeko.backend.client.RecordCollection;
import dev.cloudeko.backend.examples.v1.Project;
import dev.cloudeko.backend.examples.v1.Secret;
import io.vertx.core.Future;
import java.util.List;

public class ProjectExamples {

  private final BackendConnection connection;

  public ProjectExamples(BackendConnection connection) {
    this.connection = connection;
  }

  public Future<Secret> createSecret(String token, Secret secret) {
    return connection.asSubject(token).collection(Secret.getDefaultInstance()).create(secret)
        .string("created_by").setSubject()
        .save();
  }

  public Future<Secret> createSecretInActiveProject(String token, Secret secret) {
    Backend backend = connection.asSubject(token);
    RecordCollection<Secret> secrets = backend.collection(Secret.getDefaultInstance());
    return backend.batch()
        .require(backend.collection(Project.getDefaultInstance()).query()
            .where("id = {} AND state = {}", secret.getProjectId(), Project.State.ACTIVE))
        .add(secrets.create(secret).string("created_by").setSubject())
        .send()
        .map(response -> response.getRecords(secrets).getFirst());
  }

  public Future<Project> rename(String token, String id, String displayName) {
    return connection.asSubject(token).collection(Project.getDefaultInstance())
        .record(id).update(project -> project.toBuilder().setDisplayName(displayName).build());
  }

  public Future<List<Secret>> archive(String token, Project project) {
    Backend backend = connection.asSubject(token);
    RecordCollection<Secret> secrets = backend.collection(Secret.getDefaultInstance());
    return backend.batch()
        .add(backend.collection(Project.getDefaultInstance()).record(project.getId()).update()
            .set("state", Project.State.ARCHIVED))
        .delete(secrets.query().where("project_id = {}", project.getId()))
        .send()
        .map(response -> response.getDeletedRecords(secrets));
  }

  public Future<Void> addShiftSupervisor(String token, String account, String project) {
    Backend backend = connection.asSubject(token);
    return backend.role("shift-supervisor").setPermissions("alarms.get", "alarms.update")
        .compose(_ -> backend.collection(Project.getDefaultInstance()).record(project).access()
            .binding("shift-supervisor", account).create());
  }

  public Future<List<String>> listMembers(String token, String project) {
    return connection.asSubject(token).collection(Project.getDefaultInstance()).record(project).access().bindings().list()
        .map(bindings -> bindings.stream().map(Binding::getAccount).distinct().toList());
  }
}
