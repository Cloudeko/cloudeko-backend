package dev.cloudeko.backend.signin.impl;

import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.iam.authentication.v1.CodeAnswer;
import dev.cloudeko.iam.authentication.v1.PasskeyAnswer;
import dev.cloudeko.iam.authentication.v1.PasswordAnswer;
import dev.cloudeko.iam.authentication.v1.ProviderAnswer;
import dev.cloudeko.iam.authentication.v1.RecoveryCodeAnswer;
import dev.cloudeko.iam.authentication.v1.TotpAnswer;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;

record ChallengeAnswer(Method method, Message message) {
  static ChallengeAnswer create(ContinueFlowRequest request) {
    return switch (request.getAnswerCase()) {
      case PASSWORD -> new ChallengeAnswer(Method.METHOD_PASSWORD, PasswordAnswer.newBuilder().setPassword(request
          .getPassword().getPassword()).build());
      case NEW_PASSWORD -> new ChallengeAnswer(Method.METHOD_PASSWORD, PasswordAnswer.newBuilder().setPassword(request
          .getNewPassword().getPassword()).build());
      case TOTP -> new ChallengeAnswer(Method.METHOD_TOTP, TotpAnswer.newBuilder().setCode(request.getTotp().getCode())
          .build());
      case PASSKEY -> new ChallengeAnswer(Method.METHOD_PASSKEY, PasskeyAnswer.newBuilder().setCredential(request
          .getPasskey().getCredential()).build());
      case RECOVERY_CODE -> new ChallengeAnswer(Method.METHOD_RECOVERY_CODE, RecoveryCodeAnswer.newBuilder().setCode(
          request.getRecoveryCode().getCode()).build());
      case CODE -> new ChallengeAnswer(Method.METHOD_CODE, CodeAnswer.newBuilder().setCode(request.getCode().getCode())
          .build());
      case PROVIDER -> new ChallengeAnswer(Method.METHOD_PROVIDER, ProviderAnswer.newBuilder()
          .setProvider(request.getProvider().getProvider())
          .setCode(request.getProvider().getCode())
          .setState(request.getProvider().getState())
          .build());
      case IDENTIFIER -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Only the flow 'sign-in'"
          + " accepts the field 'identifier'.");
      case SEND_CODE -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Only the flow"
          + " 'recover-password' accepts the field 'send_code'.");
      case ANSWER_NOT_SET -> throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field 'answer' is required.");
    };
  }
}
