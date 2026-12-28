package dev.cloudeko.backend.signin.impl;

import com.google.protobuf.Any;
import com.google.protobuf.InvalidProtocolBufferException;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.iam.authentication.v1.CodeAnswer;
import dev.cloudeko.iam.authentication.v1.Exchange;
import dev.cloudeko.iam.authentication.v1.PasskeyAnswer;
import dev.cloudeko.iam.authentication.v1.PasskeyOptions;
import dev.cloudeko.iam.authentication.v1.PasswordAnswer;
import dev.cloudeko.iam.authentication.v1.ProviderAnswer;
import dev.cloudeko.iam.authentication.v1.ProviderRedirects;
import dev.cloudeko.iam.authentication.v1.RecoveryCodeAnswer;
import dev.cloudeko.iam.authentication.v1.TotpAnswer;
import dev.cloudeko.iam.authentication.v1.TotpProvisioning;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

record ExchangeStep(Exchange exchange) {

  private static final Map<String, Method> METHODS_BY_ANSWER = Map.of(PasswordAnswer.getDescriptor().getFullName(),
      Method.METHOD_PASSWORD, TotpAnswer.getDescriptor().getFullName(), Method.METHOD_TOTP,
      PasskeyAnswer.getDescriptor().getFullName(),
      Method.METHOD_PASSKEY, RecoveryCodeAnswer.getDescriptor().getFullName(),
      Method.METHOD_RECOVERY_CODE, CodeAnswer.getDescriptor().getFullName(), Method.METHOD_CODE,
      ProviderAnswer.getDescriptor().getFullName(),
      Method.METHOD_PROVIDER);

  List<Challenge> getChallenges() {
    return exchange.getChallengesList().stream().flatMap(this::toChallenges).toList();
  }

  private Stream<Challenge> toChallenges(dev.cloudeko.iam.authentication.v1.Challenge challenge) {
    Challenge.Builder builder = Challenge.newBuilder().setMethod(METHODS_BY_ANSWER.get(challenge.getMethod()));
    Any parameters = challenge.getParameters();
    try {
      if (parameters.isSameTypeAs(ProviderRedirects.getDefaultInstance())) {
        return parameters.unpackSameTypeAs(ProviderRedirects.getDefaultInstance()).getRedirectsList().stream().map(
            redirect -> builder.clone().setProvider(redirect.getProvider()).setProviderUrl(redirect.getAuthorizationUrl())
                .build());
      }
      if (parameters.isSameTypeAs(PasskeyOptions.getDefaultInstance())) {
        builder.setPasskeyOptions(parameters.unpackSameTypeAs(PasskeyOptions.getDefaultInstance()).getOptions());
      }
      if (parameters.isSameTypeAs(TotpProvisioning.getDefaultInstance())) {
        builder.setTotpUri(parameters.unpackSameTypeAs(TotpProvisioning.getDefaultInstance()).getUri());
      }
      return Stream.of(builder.build());
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("Cloudeko IAM sent a challenge that cannot be read.", failure);
    }
  }

}
