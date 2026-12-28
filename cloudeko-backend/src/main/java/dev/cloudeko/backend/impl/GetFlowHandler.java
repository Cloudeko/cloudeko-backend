package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.GetFlowRequest;
import dev.cloudeko.backend.signin.internal.FlowService;
import io.vertx.core.Future;

class GetFlowHandler extends UnaryHandler<GetFlowRequest, AuthenticationFlow> {

  private final FlowService flows;

  GetFlowHandler(FlowService flows) {
    this.flows = flows;
  }

  @Override
  protected Future<AuthenticationFlow> respond(GetFlowRequest request) {
    return flows.getFlow(request);
  }
}
