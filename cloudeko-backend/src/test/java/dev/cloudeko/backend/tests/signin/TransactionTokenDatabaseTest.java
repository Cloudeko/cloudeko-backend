package dev.cloudeko.backend.tests.signin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.within;

import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import com.google.protobuf.util.JsonFormat;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.api.v1.TransactionContext;
import dev.cloudeko.backend.api.v1.TransactionToken;
import dev.cloudeko.backend.examples.v1.User;
import dev.cloudeko.backend.signin.impl.TokenServiceImpl;
import dev.cloudeko.backend.signin.impl.TransactionTokenServiceImpl;
import dev.cloudeko.backend.signin.internal.TransactionTokenService;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.authentication.TokenCredentials;
import io.vertx.grpc.common.GrpcStatus;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public abstract class TransactionTokenDatabaseTest extends FlowDatabaseTest {

  private static final TransactionContext CONTEXT = TransactionContext.newBuilder().setTransaction("request-1")
      .setScope("/alarms").setAddress("10.0.0.7").setUserAgent("Firefox").setClaims(Struct.newBuilder().putFields(
          "display_name", Value.newBuilder().setStringValue("Anne").build()))
      .build();

  private TokenServiceImpl signer;
  private TransactionTokenService transactionTokens;
  private Tokens tokens;

  @BeforeEach
  void signIn() throws TimeoutException {
    signer = new TokenServiceImpl(iam.getKeyClient(), clock, ISSUER);
    transactionTokens = new TransactionTokenServiceImpl(signer, accessTokens, clock, ISSUER);
    tokens = signIn("anne");
  }

  private TransactionToken issue() throws TimeoutException {
    return transactionTokens.issue(tokens.getAccessToken(), CONTEXT).await(TIMEOUT);
  }

  private Throwable failAuthentication(String token) {
    return catchThrowable(() -> transactionTokens.authenticate(new TokenCredentials(token)).await(TIMEOUT));
  }

  private Throwable failRenewal(String token) {
    return catchThrowable(() -> transactionTokens.renew(token).await(TIMEOUT));
  }

  private JsonObject read(String token, int part) {
    return new JsonObject(new String(Base64.getUrlDecoder().decode(token.split("\\.")[part]), StandardCharsets.UTF_8));
  }

  @Test
  void saysWhoActsForWhichRequest() throws Exception {
    TransactionToken token = issue();

    io.vertx.ext.auth.User subject = transactionTokens.authenticate(new TokenCredentials(token.getToken())).await(TIMEOUT);

    assertThat(subject.subject()).isEqualTo("anne");
    assertThat(subject.principal().getString("sid")).isEqualTo(tokens.getSession());
    assertThat(subject.principal().getString("txn")).isEqualTo("request-1");
    assertThat(subject.principal().getLong("auth_time")).isCloseTo(clock.instant().getEpochSecond(), within(10L));
    assertThat(subject.principal().getJsonObject("tctx")).isEqualTo(new JsonObject(JsonFormat.printer().print(CONTEXT
        .getClaims())));
  }

  @Test
  void hasTheClaimsOfTheStandard() throws TimeoutException {
    TransactionToken token = issue();

    JsonObject claims = read(token.getToken(), 1);

    assertThat(read(token.getToken(), 0).getString("typ")).isEqualTo("txntoken+jwt");
    assertThat(claims.getString("iss")).isEqualTo(ISSUER);
    assertThat(claims.getValue("aud")).isIn(ISSUER, new io.vertx.core.json.JsonArray().add(ISSUER));
    assertThat(claims.getString("txn")).isEqualTo("request-1");
    assertThat(claims.getString("scope")).isEqualTo("/alarms");
    assertThat(claims.getJsonObject("rctx")).isEqualTo(new JsonObject().put("req_ip", "10.0.0.7").put("user_agent",
        "Firefox"));
    assertThat(claims.getLong("exp") - claims.getLong("iat")).isEqualTo(300);
    assertThat(token.getExpireTime().getSeconds()).isEqualTo(claims.getLong("exp"));
  }

  @Test
  void makesTheIdOfATransactionThatHasNone() throws TimeoutException {
    TransactionToken token = transactionTokens.issue(tokens.getAccessToken(), TransactionContext.getDefaultInstance())
        .await(TIMEOUT);

    assertThat(
        transactionTokens.authenticate(new TokenCredentials(token.getToken())).await(TIMEOUT).principal().getString("txn"))
        .hasSize(36);
  }

  @Test
  void leavesOutWhatTheContextDoesNotHave() throws TimeoutException {
    TransactionToken token = transactionTokens.issue(tokens.getAccessToken(), TransactionContext.getDefaultInstance())
        .await(TIMEOUT);

    JsonObject claims = read(token.getToken(), 1);

    assertThat(claims.fieldNames()).doesNotContain("scope");
    assertThat(claims.getJsonObject("rctx")).isEmpty();
    assertThat(claims.getJsonObject("tctx")).isEmpty();
  }

  @Test
  void keepsEveryTypeOfClaimThroughARenewal() throws Exception {
    JsonObject jsonContext = new JsonObject().put("name", "Žofie \"Z\"").put("empty", "").put("level", 3).put("ratio", 0.5)
        .put("isGuest", false).putNull("team").put("sites", new JsonArray().add("north").add(new JsonObject().put("id",
            7)));
    TransactionContext.Builder context = TransactionContext.newBuilder();
    JsonFormat.parser().merge(jsonContext.encode(), context.getClaimsBuilder());

    TransactionToken token = transactionTokens.issue(tokens.getAccessToken(), context.build()).await(TIMEOUT);
    TransactionToken renewedToken = transactionTokens.renew(token.getToken()).await(TIMEOUT);

    assertThat(transactionTokens.authenticate(new TokenCredentials(renewedToken.getToken())).await(TIMEOUT).principal()
        .getJsonObject("tctx")).isEqualTo(jsonContext);
  }

  @ParameterizedTest
  @ValueSource(doubles = { Double.NaN, Double.POSITIVE_INFINITY })
  void refusesANumberThatJsonDoesNotSupport(double number) {
    TransactionContext context = TransactionContext.newBuilder().setClaims(Struct.newBuilder().putFields("level", Value
        .newBuilder().setNumberValue(number).build())).build();

    assertFailure(catchThrowable(() -> transactionTokens.issue(tokens.getAccessToken(), context).await(TIMEOUT)),
        GrpcStatus.INVALID_ARGUMENT, "'claims'");
  }

  @Test
  void needsALiveSession() throws TimeoutException {
    sessions.end(tokens.getSession()).await(TIMEOUT);

    assertFailure(catchThrowable(this::issue), GrpcStatus.UNAUTHENTICATED);
    assertFailure(catchThrowable(() -> transactionTokens.issue("made up", CONTEXT).await(TIMEOUT)),
        GrpcStatus.UNAUTHENTICATED, "The access token is not valid, or its session has ended.");
  }

  @Test
  void expiresAfterFiveMinutes() throws TimeoutException {
    TransactionToken token = issue();

    clock.add(Duration.ofMinutes(5));

    assertFailure(failAuthentication(token.getToken()), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void renewsAnExpiredTokenWithTheSameSubjectAndTransaction() throws Exception {
    TransactionToken token = issue();
    clock.add(Duration.ofHours(23));

    TransactionToken renewedToken = transactionTokens.renew(token.getToken()).await(TIMEOUT);
    io.vertx.ext.auth.User subject = transactionTokens.authenticate(new TokenCredentials(renewedToken.getToken()))
        .await(TIMEOUT);

    assertThat(subject.subject()).isEqualTo("anne");
    assertThat(subject.principal().getString("txn")).isEqualTo("request-1");
    assertThat(subject.principal().getJsonObject("tctx")).isEqualTo(new JsonObject(JsonFormat.printer().print(CONTEXT
        .getClaims())));
  }

  @Test
  void countsTheDayFromTheStartOfTheTransaction() throws TimeoutException {
    TransactionToken token = issue();
    clock.add(Duration.ofHours(23));
    TransactionToken renewedToken = transactionTokens.renew(token.getToken()).await(TIMEOUT);

    clock.add(Duration.ofHours(1).plusSeconds(1));

    assertFailure(failRenewal(renewedToken.getToken()), GrpcStatus.UNAUTHENTICATED, "24 h");
  }

  @Test
  void renewsNothingAfterTheSessionOrTheAccountHasEnded() throws TimeoutException {
    TransactionToken token = issue();
    TransactionToken bobToken = transactionTokens.issue(signIn("bob").getAccessToken(), CONTEXT).await(TIMEOUT);

    sessions.end(tokens.getSession()).await(TIMEOUT);
    write(ALARM_SERVICE, update(User.newBuilder().setId("bob").setDisabled(true).build(), "disabled"));

    assertFailure(failRenewal(token.getToken()), GrpcStatus.UNAUTHENTICATED);
    assertFailure(failRenewal(bobToken.getToken()), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void letsNoServiceTokenActAsAnAccount() throws TimeoutException {
    TransactionToken token = transactionTokens.issueForService("anne").await(TIMEOUT);

    assertThat(read(token.getToken(), 1).getString("sub")).isEqualTo("service:anne");
    assertFailure(failAuthentication(token.getToken()), GrpcStatus.UNAUTHENTICATED, "service");
    assertFailure(failRenewal(token.getToken()), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void takesNoOtherToken() throws TimeoutException {
    String token = issue().getToken();
    String changedToken = token.substring(0, token.lastIndexOf('.') - 2) + "AA" + token.substring(token.lastIndexOf('.'));
    String otherType = signer.sign("at+jwt", ISSUER, clock.instant().plus(Duration.ofMinutes(5)), new JsonObject())
        .await(TIMEOUT);
    String otherAudience = signer.sign("txntoken+jwt", "grafana", clock.instant().plus(Duration.ofMinutes(5)), new JsonObject())
        .await(TIMEOUT);

    for (String invalidToken : new String[] { changedToken, otherType, otherAudience, tokens.getAccessToken(), "",
        "made up" }) {
      assertFailure(failAuthentication(invalidToken), GrpcStatus.UNAUTHENTICATED);
    }
  }

  @Test
  void publishesTheKeyThatVerifiesTheTokens() throws TimeoutException {
    JsonObject key = iam.getKeyClient().listPublicKeys().await(TIMEOUT).stream().filter(publicKey -> publicKey
        .getString("alg").equals("ES256")).findFirst().orElseThrow();

    assertThat(key.fieldNames()).contains("kty", "crv", "x", "y", "kid").doesNotContain("d");
    assertThat(key.getString("kid")).isEqualTo(read(issue().getToken(), 0).getString("kid"));
  }
}
