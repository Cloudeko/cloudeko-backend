package dev.cloudeko.backend.signin.impl;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.cloudeko.backend.account.internal.SecretCipher;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationFlow.Status;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.storage.v1.FlowEntity;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.util.List;

record Flow(FlowEntity entity, List<Challenge> challenges) {

  private static final int MAX_FAILURES = 5;

  Flow {
    challenges = List.copyOf(challenges);
  }

  static Flow create(FlowEntity entity, SecretCipher cipher) {
    try {
      return new Flow(entity, AuthenticationFlow.parseFrom(cipher.decrypt(entity.getId(), entity.getEncryptedChallenges()))
          .getChallengesList());
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("The challenges of a flow cannot be read.", failure);
    }
  }

  FlowEntity toEntity(SecretCipher cipher) {
    return entity.toBuilder().setEncryptedChallenges(cipher.encrypt(entity.getId(), AuthenticationFlow.newBuilder()
        .addAllChallenges(challenges).build().toByteArray())).build();
  }

  void checkRevision(long revision) {
    if (entity.getRevision() != revision) {
      throw new StatusException(GrpcStatus.ABORTED, "The flow is at revision " + entity.getRevision()
          + ". Read it again.");
    }
    if (entity.getFailureCount() >= MAX_FAILURES) {
      throw new StatusException(GrpcStatus.RESOURCE_EXHAUSTED, "The flow had too many wrong attempts. Start a"
          + " new flow.");
    }
  }

  void checkStatus(Status status) {
    if (!hasStatus(status)) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "This step requires the status '" + status
          .name() + "', but the flow has the status '" + entity.getStatus() + "'.");
    }
  }

  void checkMethod(Method method) {
    if (challenges.stream().noneMatch(challenge -> challenge.getMethod() == method)) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "The flow does not offer the method"
          + " '" + method.name().replace("METHOD_", "")
          + "' at the status '" + entity.getStatus() + "'.");
    }
  }

  boolean hasStatus(Status status) {
    return entity.getStatus().equals(status.name());
  }

  Flow toNextStep(FlowEntity changes, List<Challenge> next) {
    return new Flow(changes.toBuilder().setRevision(entity.getRevision() + 1).build(), next);
  }
}
