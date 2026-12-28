package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.StartFlowRequest;
import dev.cloudeko.backend.signin.internal.FlowService;
import io.vertx.core.Future;

class StartFlowHandler extends UnaryHandler<StartFlowRequest, AuthenticationFlow> {

  private final FlowService flows;

  StartFlowHandler(FlowService flows) {
    this.flows = flows;
  }

  @Override
  protected Future<AuthenticationFlow> respond(StartFlowRequest request) {
    return flows.startFlow(request);
  }
}
