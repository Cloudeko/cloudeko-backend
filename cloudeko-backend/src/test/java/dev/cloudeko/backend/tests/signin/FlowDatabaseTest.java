package dev.cloudeko.backend.tests.signin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.CodeAnswer;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.GetFlowRequest;
import dev.cloudeko.backend.api.v1.IdentifierAnswer;
import dev.cloudeko.backend.api.v1.Method;
import dev.cloudeko.backend.api.v1.PasskeyAnswer;
import dev.cloudeko.backend.api.v1.PasswordAnswer;
import dev.cloudeko.backend.api.v1.ProviderAnswer;
import dev.cloudeko.backend.api.v1.StartFlowRequest;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.signin.impl.AccessTokenServiceImpl;
import dev.cloudeko.backend.signin.impl.FlowServiceImpl;
import dev.cloudeko.backend.signin.impl.SignInServiceImpl;
import dev.cloudeko.backend.signin.internal.SignInService;
import dev.cloudeko.backend.tests.record.RecordDatabaseTest;
import dev.cloudeko.iam.AuthenticationOptions;
import dev.cloudeko.iam.ProviderOptions;
import io.netty.handler.codec.http.QueryStringDecoder;
import java.security.InvalidKeyException;
import java.time.Instant;
import java.util.concurrent.TimeoutException;
import java.util.function.UnaryOperator;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.BeforeEach;

public abstract class FlowDatabaseTest extends RecordDatabaseTest {

  protected static final String ISSUER = "https://plant.example.com";
  protected static final String PASSWORD = "correct horse";

  private final TimeBasedOneTimePasswordGenerator totpGenerator = new TimeBasedOneTimePasswordGenerator();

  protected FakeProvider provider;
  protected AccessTokenServiceImpl accessTokens;
  protected FlowServiceImpl flows;
  protected SignInService signIns;

  @Override
  protected AuthenticationOptions authenticationOptions() throws TimeoutException {
    provider = new FakeProvider(vertx);
    provider.start().await(TIMEOUT);
    return super.authenticationOptions().addProvider(new ProviderOptions().setName("acme").setAuth(provider.client())
        .setRedirectUri(ISSUER + "/callback/acme"));
  }

  @BeforeEach
  void createFlows() throws TimeoutException {
    savePeopleCollections();
    accessTokens = backend.accessTokens;
    flows = new FlowServiceImpl(database, rootKey, clock, iam, backend.accounts, sessions, accessTokens,
        ISSUER, true);
    signIns = new SignInServiceImpl(database, clock, flows, accessTokens);
    write(ALARM_SERVICE,
        create(User.newBuilder().setId("anne").setUsername("Anne").setEmail("Anne@example.com").build(), PASSWORD),
        create(User.newBuilder().setId("bob").setUsername("bob").build(), PASSWORD));
  }

  protected AuthenticationFlow start(String definition) throws TimeoutException {
    return flows.startFlow(StartFlowRequest.newBuilder().setDefinition(definition).build()).await(TIMEOUT);
  }

  protected AuthenticationFlow start(String definition, Tokens tokens) throws TimeoutException {
    return flows.startFlow(StartFlowRequest.newBuilder().setDefinition(definition).setAccessToken(tokens.getAccessToken())
        .build()).await(TIMEOUT);
  }

  protected AuthenticationFlow getFlow(String id) throws TimeoutException {
    return flows.getFlow(GetFlowRequest.newBuilder().setId(id).build()).await(TIMEOUT);
  }

  protected AuthenticationFlow getFlow(String id, Tokens tokens) throws TimeoutException {
    return flows.getFlow(GetFlowRequest.newBuilder().setId(id).setAccessToken(tokens.getAccessToken()).build()).await(TIMEOUT);
  }

  protected AuthenticationFlow answer(AuthenticationFlow flow, UnaryOperator<ContinueFlowRequest.Builder> answer)
      throws TimeoutException {
    return flows.continueFlow(answer.apply(ContinueFlowRequest.newBuilder().setId(flow.getId()).setRevision(flow
        .getRevision())).build()).await(TIMEOUT);
  }

  protected Throwable failAnswer(AuthenticationFlow flow, UnaryOperator<ContinueFlowRequest.Builder> answer) {
    return catchThrowable(() -> answer(flow, answer));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> identifier(String identifier) {
    return request -> request.setIdentifier(IdentifierAnswer.newBuilder().setIdentifier(identifier));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> password(String identifier, String password) {
    return request -> request.setPassword(PasswordAnswer.newBuilder().setIdentifier(identifier).setPassword(password));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> newPassword(String password) {
    return request -> request.setNewPassword(PasswordAnswer.newBuilder().setPassword(password));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> totp(String code) {
    return request -> request.setTotp(CodeAnswer.newBuilder().setCode(code));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> recoveryCode(String code) {
    return request -> request.setRecoveryCode(CodeAnswer.newBuilder().setCode(code));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> sendCode(String identifier) {
    return request -> request.setSendCode(IdentifierAnswer.newBuilder().setIdentifier(identifier));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> code(String code) {
    return request -> request.setCode(CodeAnswer.newBuilder().setCode(code));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> passkey(String credential) {
    return request -> request.setPasskey(PasskeyAnswer.newBuilder().setCredential(credential));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> provider(FakeProvider.Callback callback) {
    return request -> request.setProvider(ProviderAnswer.newBuilder().setProvider("acme").setCode(callback.code())
        .setState(callback.state()));
  }

  protected UnaryOperator<ContinueFlowRequest.Builder> as(Tokens tokens,
      UnaryOperator<ContinueFlowRequest.Builder> answer) {
    return request -> answer.apply(request.setAccessToken(tokens.getAccessToken()));
  }

  protected Challenge challenge(AuthenticationFlow flow, Method method) {
    return flow.getChallengesList().stream().filter(challenge -> challenge.getMethod() == method).findFirst()
        .orElseThrow();
  }

  protected Tokens signIn(String username) throws TimeoutException {
    AuthenticationFlow flow = answer(start("sign-in"), password(username, PASSWORD));
    assertThat(flow.getStatus()).isEqualTo(AuthenticationFlow.Status.COMPLETE);
    return flow.getTokens();
  }

  protected SecretKey addTotp(Tokens tokens) throws Exception {
    AuthenticationFlow flow = start("add-totp", tokens);
    String secret = new QueryStringDecoder(challenge(flow, Method.METHOD_TOTP).getTotpUri()).parameters().get("secret")
        .getFirst();
    SecretKey key = new SecretKeySpec(new Base32().decode(secret), totpGenerator.getAlgorithm());
    answer(flow, as(tokens, totp(totpCode(key, Instant.now().minus(totpGenerator.getTimeStep())))));
    return key;
  }

  protected String totpCode(SecretKey key, Instant time) throws InvalidKeyException {
    return totpGenerator.generateOneTimePasswordString(key, time);
  }

  protected VirtualPasskey addPasskey(Tokens tokens) throws TimeoutException {
    AuthenticationFlow flow = start("add-passkey", tokens);
    VirtualPasskey passkey = new VirtualPasskey(ISSUER);
    answer(flow, as(tokens, passkey(passkey.create(challenge(flow, Method.METHOD_PASSKEY).getPasskeyOptions()))));
    return passkey;
  }
}
