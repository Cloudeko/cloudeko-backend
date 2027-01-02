package dev.cloudeko.backend.openid.impl;

import dev.cloudeko.backend.access.internal.Session;
import dev.cloudeko.backend.access.internal.SessionClient;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.signin.internal.SignIn;
import dev.cloudeko.backend.signin.internal.SignInRequest.BrowserSignIn;
import dev.cloudeko.backend.signin.internal.SignInRequest.DeviceSignIn;
import dev.cloudeko.backend.signin.internal.SignInService;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.vertx.core.Future;
import io.vertx.ext.web.RoutingContext;
import java.time.Duration;

class ContinueHandler extends EndpointHandler {

  private static final Duration SESSION_LIFETIME = Duration.ofDays(30);
  private static final String SIGN_IN_NOT_FOUND = "The sign-in has expired, or another browser started it. Start again from the"
      + " application.";

  private final SignInService signIns;
  private final SessionClient sessions;
  private final AuthorizationCodeService codes;

  ContinueHandler(SignInService signIns, SessionClient sessions, AuthorizationCodeService codes) {
    this.signIns = signIns;
    this.sessions = sessions;
    this.codes = codes;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    Secret browserSecret = new BrowserCookies(context).find(BrowserCookies.FLOW).orElseThrow(() -> new ErrorPageException(
        SIGN_IN_NOT_FOUND));
    Secret completionCode = new Secret(readParameter(context, "completion_code"));
    return signIns.complete(readParameter(context, "flow"), browserSecret, completionCode).compose(match -> {
      SignIn signIn = match.orElseThrow(() -> new ErrorPageException(SIGN_IN_NOT_FOUND));
      return switch (signIn.request()) {
        case BrowserSignIn request -> returnToClient(context, request, signIn.session());
        case DeviceSignIn _ -> sendPage(context.response(), HttpResponseStatus.OK, "You are signed in", "<p>You can close"
            + " this page and go back to your device.</p>");
      };
    });
  }

  private Future<Void> returnToClient(RoutingContext context, BrowserSignIn request, Session session) {
    return sessions.createCookie(session.id()).compose(cookie -> codes.issue(request, session).compose(response -> {
      new BrowserCookies(context).add(BrowserCookies.SESSION, cookie, SESSION_LIFETIME);
      return redirect(context, response.toURI().toString());
    }));
  }
}
