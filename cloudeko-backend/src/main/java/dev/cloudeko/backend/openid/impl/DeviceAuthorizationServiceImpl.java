package dev.cloudeko.backend.openid.impl;

import com.google.protobuf.util.Timestamps;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.device.DeviceAuthorizationGrantError;
import com.nimbusds.oauth2.sdk.device.DeviceAuthorizationSuccessResponse;
import com.nimbusds.oauth2.sdk.device.DeviceCode;
import com.nimbusds.oauth2.sdk.device.UserCode;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.account.internal.SecretCipher;
import dev.cloudeko.backend.openid.internal.DeviceAuthorizationService;
import dev.cloudeko.backend.storage.internal.DeviceAuthorizationBackend;
import dev.cloudeko.backend.storage.v1.DeviceAuthorizationEntity;
import dev.cloudeko.data.Database;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;

public class DeviceAuthorizationServiceImpl implements DeviceAuthorizationService {

  private static final Duration LIFETIME = Duration.ofMinutes(15);
  private static final Duration POLL_INTERVAL = Duration.ofSeconds(5);

  private final DeviceAuthorizationBackend devices;
  private final SessionClient sessions;
  private final SecretCipher cipher;
  private final InstantSource clock;
  private final String url;

  public DeviceAuthorizationServiceImpl(Database database, SessionClient sessions, SecretCipher cipher, InstantSource clock,
      String issuer) {
    this.devices = new DeviceAuthorizationBackend(database);
    this.sessions = sessions;
    this.cipher = cipher;
    this.clock = clock;
    this.url = issuer + "/oauth2/device";
  }

  @Override
  public Future<DeviceAuthorizationSuccessResponse> create(String client, String scope) {
    Secret deviceCode = Secret.create();
    UserCode userCode = new UserCode();
    Instant time = clock.instant();
    DeviceAuthorizationEntity entity = DeviceAuthorizationEntity.newBuilder()
        .setDeviceCodeHash(deviceCode.hash())
        .setUserCode(userCode.getValue())
        .setClient(client)
        .setScope(scope)
        .setExpireTime(Timestamps.fromMillis(time.plus(LIFETIME).toEpochMilli()))
        .build();
    return devices.table().returning(devices.delete().where(Filter.lte("expire_time", time)))
        .compose(this::endUnusedSessions)
        .compose(_ -> devices.insert(entity))
        .map(_ -> new DeviceAuthorizationSuccessResponse(new DeviceCode(deviceCode.value()), userCode, URI.create(url), URI
            .create(url + "?user_code=" + userCode.getValue()), LIFETIME.toSeconds(), POLL_INTERVAL.toSeconds(), null));
  }

  @Override
  public Future<Optional<DeviceAuthorizationEntity>> find(String userCode) {
    String letters = UserCode.stripIllegalChars(userCode, UserCode.LETTER_CHAR_SET);
    Filter condition = Filter.and(Filter.eq("user_code", letters.replaceFirst("^(.{4})", "$1-")), Filter.eq("session", ""),
        Filter.gt("expire_time", clock.instant()));
    return devices.first(devices.query().where(condition));
  }

  @Override
  public Future<Secret> redeem(String client, DeviceCode code) {
    Filter condition = Filter.and(Filter.eq("device_code_hash", new Secret(code.getValue()).hash()), Filter.gt("expire_time",
        clock.instant()));
    return devices.first(devices.query().where(condition)).compose(match -> {
      DeviceAuthorizationEntity device = match.orElseThrow(() -> new OAuthException(
          DeviceAuthorizationGrantError.EXPIRED_TOKEN.setDescription("The device code is wrong or has expired.")));
      if (!device.getClient().equals(client)) {
        throw new OAuthException(OAuth2Error.INVALID_GRANT.setDescription("The device code belongs to another client"
            + " application."));
      }
      if (device.getSession().isEmpty()) {
        throw new OAuthException(DeviceAuthorizationGrantError.AUTHORIZATION_PENDING);
      }
      return devices.execute(devices.delete().where(condition)).map(count -> {
        if (count == 0) {
          throw new OAuthException(OAuth2Error.INVALID_GRANT.setDescription("The device code was used before."));
        }
        return new Secret(new String(cipher.decrypt(device.getUserCode(), device.getEncryptedRefreshToken()),
            StandardCharsets.UTF_8));
      });
    });
  }

  /**
   * Ends the sessions whose tokens the device never asked for.
   */
  private Future<?> endUnusedSessions(List<DeviceAuthorizationEntity> expiredDevices) {
    return Future.join(expiredDevices.stream().filter(device -> !device.getSession().isEmpty()).map(device -> sessions.end(
        device.getSession())).toList());
  }
}
