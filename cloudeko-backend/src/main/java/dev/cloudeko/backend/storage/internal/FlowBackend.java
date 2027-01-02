package dev.cloudeko.backend.storage.internal;

import com.google.protobuf.ByteString;
import dev.cloudeko.backend.storage.v1.FlowEntity;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.LockMode;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.time.Instant;
import java.util.Optional;

public record FlowBackend(Database database) implements Backend<FlowEntity, String> {

  private static final String EVERY_FIELD = "*";

  @Override
  public FlowEntity prototype() {
    return FlowEntity.getDefaultInstance();
  }

  public Future<FlowEntity> replace(FlowEntity flow) {
    return database.transaction(_ -> first(query().where(Filter.and(Filter.eq("id", flow.getId()), Filter.eq("revision",
        flow.getRevision() - 1))).lock(LockMode.UPDATE)).compose(entity -> entity.isPresent()
            ? update(flow, EVERY_FIELD).map(flow)
            : Future.failedFuture(new StatusException(GrpcStatus.ABORTED, "The flow is at another step. Read it"
                + " again."))));
  }

  public Future<Optional<FlowEntity>> redeemCompletionCode(String id, ByteString cookieHash, ByteString codeHash,
      Instant time) {
    Filter condition = Filter.and(Filter.eq("id", id), Filter.eq("cookie_hash", cookieHash), Filter.eq("completion_code_hash",
        codeHash), Filter.gt("expire_time", time));
    return first(query().where(condition)).compose(flow -> execute(update().unset("completion_code_hash").unset(
        "encrypted_refresh_token").where(condition)).map(
            count -> count == 1 ? flow : Optional.empty()));
  }
}
