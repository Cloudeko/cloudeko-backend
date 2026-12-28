package dev.cloudeko.backend.impl;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Timestamp;
import com.google.protobuf.util.JsonFormat;
import dev.cloudeko.backend.api.v1.GetSubjectRequest;
import dev.cloudeko.backend.api.v1.Subject;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.User;

class GetSubjectHandler extends UnaryHandler<GetSubjectRequest, Subject> {

  @Override
  protected Future<Subject> respond(GetSubjectRequest request) {
    User user = getUser();
    if (user.subject() == null) {
      return Future.succeededFuture(Subject.getDefaultInstance());
    }
    JsonObject claims = user.principal();
    Subject.Builder subject = Subject.newBuilder()
        .setAccount(user.subject())
        .setSession(claims.getString("sid"))
        .setTransaction(claims.getString("txn", ""))
        .setAuthenticationTime(Timestamp.newBuilder().setSeconds(claims.getLong("auth_time")));
    try {
      JsonFormat.parser().merge(claims.getJsonObject("tctx", new JsonObject()).encode(), subject.getClaimsBuilder());
      return Future.succeededFuture(subject.build());
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("The claims of a token cannot be read.", failure);
    }
  }
}
