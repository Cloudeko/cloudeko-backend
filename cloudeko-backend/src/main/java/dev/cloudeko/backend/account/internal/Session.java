package dev.cloudeko.backend.account.internal;

import com.google.protobuf.util.Timestamps;
import dev.cloudeko.backend.storage.v1.SessionEntity;
import dev.cloudeko.iam.AuthenticationOptions;
import java.time.Duration;
import java.time.Instant;

public record Session(SessionEntity entity) {

  private static final Duration IDLE_LIFETIME = AuthenticationOptions.DEFAULT_IDLE_LIFETIME;
  private static final Duration MAX_LIFETIME = AuthenticationOptions.DEFAULT_SESSION_LIFETIME;

  public static Session create(String id, String account, Instant time) {
    return new Session(SessionEntity.newBuilder().setId(id).setAccount(account).setSignInTime(Timestamps.fromMillis(time
        .toEpochMilli())).build()).withNewExpireTime(time);
  }

  public String getId() {
    return entity.getId();
  }

  public String getAccount() {
    return entity.getAccount();
  }

  public Instant getSignInTime() {
    return Instant.ofEpochMilli(Timestamps.toMillis(entity.getSignInTime()));
  }

  public Session withNewExpireTime(Instant time) {
    Instant idleExpireTime = time.plus(IDLE_LIFETIME);
    Instant maxExpireTime = getSignInTime().plus(MAX_LIFETIME);
    Instant expireTime = idleExpireTime.isBefore(maxExpireTime) ? idleExpireTime : maxExpireTime;
    return new Session(entity.toBuilder().setExpireTime(Timestamps.fromMillis(expireTime.toEpochMilli())).build());
  }
}
