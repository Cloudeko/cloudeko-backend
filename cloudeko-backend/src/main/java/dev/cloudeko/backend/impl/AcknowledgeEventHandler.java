package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.AcknowledgeEventRequest;
import dev.cloudeko.backend.trigger.internal.TriggerService;
import io.vertx.core.Future;

class AcknowledgeEventHandler extends UnaryHandler<AcknowledgeEventRequest, Empty> {

  private final TriggerService triggers;

  AcknowledgeEventHandler(TriggerService triggers) {
    this.triggers = triggers;
  }

  @Override
  protected Future<Empty> respond(AcknowledgeEventRequest request) {
    return triggers.acknowledge(request.getCollection(), request.getTrigger(), request.getEvent())
        .map(Empty.getDefaultInstance());
  }
}
