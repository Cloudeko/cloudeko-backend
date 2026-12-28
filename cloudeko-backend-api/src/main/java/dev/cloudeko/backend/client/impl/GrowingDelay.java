package dev.cloudeko.backend.client.impl;

import java.time.Duration;

public class GrowingDelay {

  private final Duration first;
  private final Duration maxDelay;
  private Duration next;

  public GrowingDelay(Duration first, Duration maxDelay) {
    this.first = first;
    this.maxDelay = maxDelay;
    this.next = first;
  }

  public Duration next() {
    Duration delay = next;
    Duration nextDelay = delay.multipliedBy(2);
    next = nextDelay.compareTo(maxDelay) < 0 ? nextDelay : maxDelay;
    return delay;
  }

  public void reset() {
    next = first;
  }
}
