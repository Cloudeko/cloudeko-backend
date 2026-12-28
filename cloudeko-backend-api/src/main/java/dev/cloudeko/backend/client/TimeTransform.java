package dev.cloudeko.backend.client;

import com.google.protobuf.util.Durations;
import dev.cloudeko.backend.api.v1.FieldTransform;
import java.time.Duration;

public class TimeTransform<T> {

  private final WriteRequest<T> request;
  private final String field;

  TimeTransform(WriteRequest<T> request, String field) {
    this.request = request;
    this.field = field;
  }

  /**
   * Sets the time to the current time.
   *
   * @return the request that this field belongs to
   */
  public WriteRequest<T> setNow() {
    return setNowPlus(Duration.ZERO);
  }

  /**
   * Sets the time to a point before or after the current time. For example, {@code Duration.ofDays(7)} is one week from
   * now.
   *
   * @param duration the time to add, which can be negative
   * @return the request that this field belongs to
   */
  public WriteRequest<T> setNowPlus(Duration duration) {
    return request.transform(FieldTransform.newBuilder().setField(field).setNowPlus(Durations.fromNanos(duration
        .toNanos())).build());
  }
}
