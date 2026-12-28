package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.signin.internal.FlowService;
import io.vertx.core.Future;

class ContinueFlowHandler extends UnaryHandler<ContinueFlowRequest, AuthenticationFlow> {

  private final FlowService flows;

  ContinueFlowHandler(FlowService flows) {
    this.flows = flows;
  }

  @Override
  protected Future<AuthenticationFlow> respond(ContinueFlowRequest request) {
    return flows.continueFlow(request);
  }
}
