package dev.cloudeko.backend.tests.signin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.protobuf.util.Timestamps;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.Session;
import dev.cloudeko.backend.api.v1.Tokens;
import io.vertx.grpc.common.GrpcStatus;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

public abstract class SessionDatabaseTest extends FlowDatabaseTest {

  private static final Device LAPTOP = createDevice("192.0.2.1", "Firefox on a laptop");
  private static final Device PHONE = createDevice("2001:db8::7", "Chrome on a phone");

  private static Device createDevice(String address, String userAgent) {
    return Device.newBuilder().setAddress(address).setUserAgent(userAgent).build();
  }

  private Tokens signIn(String username, Device device) throws TimeoutException {
    return answer(start("sign-in"), request -> password(username, PASSWORD).apply(request.setDevice(device))).getTokens();
  }

  private Tokens refresh(Tokens tokens, Device device) throws TimeoutException {
    return accessTokens.refresh(tokens.getRefreshToken(), device).await(TIMEOUT);
  }

  private List<Session> listSessions(String account) throws TimeoutException {
    return sessions.listByAccount(account).await(TIMEOUT);
  }

  @Test
  void listsTheDeviceOfEachSession() throws TimeoutException {
    Tokens laptopTokens = signIn("anne", LAPTOP);
    Tokens phoneTokens = signIn("anne", PHONE);
    signIn("bob", PHONE);

    List<Session> anneSessions = listSessions("anne");

    assertThat(anneSessions).extracting(Session::getId).containsExactly(laptopTokens.getSession(), phoneTokens.getSession());
    assertThat(anneSessions).extracting(Session::getDevice).containsExactly(LAPTOP, PHONE);
    assertThat(anneSessions).allSatisfy(session -> {
      assertThat(session.getAccount()).isEqualTo("anne");
      assertThat(session.getClient()).isEmpty();
      assertThat(session.getLastSeenTime()).isEqualTo(session.getCreateTime());
      assertThat(Duration.ofMillis(Timestamps.toMillis(session.getExpireTime()) - Timestamps.toMillis(session
          .getCreateTime()))).isEqualTo(Duration.ofDays(7));
    });
  }

  @Test
  void listsASessionWithoutADevice() throws TimeoutException {
    signIn("anne");

    assertThat(listSessions("anne")).singleElement().satisfies(session -> assertThat(session.hasDevice()).isFalse());
    assertThat(listSessions("bob")).isEmpty();
    assertThat(listSessions("made-up")).isEmpty();
  }

  @Test
  void updatesTheSessionWhenItIsRefreshed() throws TimeoutException {
    Tokens tokens = signIn("anne", LAPTOP);
    Session firstSession = listSessions("anne").getFirst();

    refresh(tokens, PHONE);

    assertThat(listSessions("anne")).singleElement().satisfies(session -> {
      assertThat(session.getId()).isEqualTo(firstSession.getId());
      assertThat(session.getDevice()).isEqualTo(PHONE);
      assertThat(session.getCreateTime()).isEqualTo(firstSession.getCreateTime());
      assertThat(Timestamps.compare(session.getLastSeenTime(), firstSession.getLastSeenTime())).isPositive();
    });
  }

  @Test
  void keepsTheDeviceWhenARefreshNamesNone() throws TimeoutException {
    refresh(signIn("anne", LAPTOP), Device.getDefaultInstance());

    assertThat(listSessions("anne")).singleElement().satisfies(session -> {
      assertThat(session.getDevice()).isEqualTo(LAPTOP);
      assertThat(Timestamps.compare(session.getLastSeenTime(), session.getCreateTime())).isNotNegative();
    });
  }

  @Test
  void cutsALongUserAgent() throws TimeoutException {
    signIn("anne", createDevice("192.0.2.1", "\uD83D\uDCBB".repeat(600)));

    assertThat(listSessions("anne").getFirst().getDevice().getUserAgent()).isEqualTo("\uD83D\uDCBB".repeat(500));
  }

  @Test
  void removesControlCharactersFromAUserAgent() throws TimeoutException {
    signIn("anne", createDevice("192.0.2.1", "Fire\nfox\u0000 \"1\""));

    assertThat(listSessions("anne").getFirst().getDevice().getUserAgent()).isEqualTo("Firefox \"1\"");
  }

  @Test
  void findsASessionUntilItEnds() throws TimeoutException {
    Tokens tokens = signIn("anne");

    assertThat(sessions.find(tokens.getSession()).await(TIMEOUT)).hasValueSatisfying(session -> assertThat(session.account())
        .isEqualTo("anne"));
    sessions.end(tokens.getSession()).await(TIMEOUT);
    sessions.end(tokens.getSession()).await(TIMEOUT);

    assertThat(sessions.find(tokens.getSession()).await(TIMEOUT)).isEmpty();
    assertThat(sessions.find("made-up").await(TIMEOUT)).isEmpty();
    assertThat(listSessions("anne")).isEmpty();
  }

  @Test
  void endsOnlyTheSessionsOfTheAccount() throws TimeoutException {
    signIn("anne");
    signIn("anne");
    Tokens bobTokens = signIn("bob");

    sessions.endByAccount("anne").await(TIMEOUT);

    assertThat(listSessions("anne")).isEmpty();
    assertThat(listSessions("bob")).extracting(Session::getId).containsExactly(bobTokens.getSession());
  }

  @Test
  void leavesOutASessionThatHasExpired() throws TimeoutException {
    Tokens tokens = signIn("anne");

    pool.query("UPDATE iam_session SET idle_expire_time = create_time").execute().await(TIMEOUT);

    assertThat(listSessions("anne")).isEmpty();
    assertThat(sessions.find(tokens.getSession()).await(TIMEOUT)).isEmpty();
    assertFailure(catchThrowable(() -> refresh(tokens, LAPTOP)), GrpcStatus.UNAUTHENTICATED);
  }

  @Test
  void findsTheSessionOfABrowserByItsCookie() throws TimeoutException {
    Tokens tokens = signIn("anne", LAPTOP);
    Tokens otherTokens = signIn("anne", PHONE);
    Secret cookie = sessions.createCookie(tokens.getSession()).await(TIMEOUT);

    assertThat(sessions.findByCookie(cookie).await(TIMEOUT)).hasValueSatisfying(session -> assertThat(session.id())
        .isEqualTo(tokens.getSession()));
    assertThat(listSessions("anne")).extracting(Session::getDevice).containsExactly(LAPTOP, PHONE);
    String secret = cookie.value().substring(cookie.value().indexOf('.'));
    for (String value : List.of(otherTokens.getSession() + secret, tokens.getSession() + ".x", tokens.getSession() + ".",
        tokens.getSession(), secret, "", "made-up.x")) {
      assertThat(sessions.findByCookie(new Secret(value)).await(TIMEOUT)).as(value).isEmpty();
    }
  }

  @Test
  void replacesTheCookieOfASession() throws TimeoutException {
    Tokens tokens = signIn("anne");
    Secret firstCookie = sessions.createCookie(tokens.getSession()).await(TIMEOUT);
    Secret secondCookie = sessions.createCookie(tokens.getSession()).await(TIMEOUT);

    assertThat(sessions.findByCookie(firstCookie).await(TIMEOUT)).isEmpty();
    assertThat(sessions.findByCookie(secondCookie).await(TIMEOUT)).isPresent();
    sessions.end(tokens.getSession()).await(TIMEOUT);
    assertThat(sessions.findByCookie(secondCookie).await(TIMEOUT)).isEmpty();
  }
}
