package dev.cloudeko.backend.openid.impl;

import dev.cloudeko.backend.signin.internal.SignInService;
import io.netty.handler.codec.http.QueryStringEncoder;
import io.vertx.core.Future;
import io.vertx.ext.web.RoutingContext;

class CallbackHandler extends EndpointHandler {

  private final SignInService signIns;
  private final String loginUrl;

  CallbackHandler(SignInService signIns, String loginUrl) {
    this.signIns = signIns;
    this.loginUrl = loginUrl;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    String state = readParameter(context, "state");
    return signIns.findFlow(state).compose(flow -> {
      QueryStringEncoder url = new QueryStringEncoder(loginUrl);
      url.addParam("flow", flow.orElseThrow(() -> new ErrorPageException("The sign-in has expired. Start again from the"
          + " application.")));
      url.addParam("provider", context.pathParam("provider"));
      if (readParameter(context, "code").isEmpty()) {
        url.addParam("error", readParameter(context, "error"));
      } else {
        url.addParam("code", readParameter(context, "code"));
        url.addParam("state", state);
      }
      return redirect(context, url.toString());
    });
  }
}
