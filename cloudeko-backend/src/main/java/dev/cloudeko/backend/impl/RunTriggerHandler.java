package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.RunTriggerRequest;
import dev.cloudeko.backend.api.v1.WriteEvent;
import dev.cloudeko.backend.collection.internal.CollectionStream;
import dev.cloudeko.backend.trigger.internal.TriggerService;

class RunTriggerHandler extends StreamHandler<RunTriggerRequest, WriteEvent> {

  private final TriggerService triggers;

  RunTriggerHandler(TriggerService triggers) {
    this.triggers = triggers;
  }

  @Override
  protected CollectionStream<WriteEvent> createStream(RunTriggerRequest request) {
    return triggers.startRun(request.getCollection(), request.getTrigger());
  }
}
