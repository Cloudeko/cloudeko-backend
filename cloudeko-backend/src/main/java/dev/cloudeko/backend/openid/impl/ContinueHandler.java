package dev.cloudeko.backend.openid.impl;

import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.signin.internal.SignIn;
import dev.cloudeko.backend.signin.internal.SignInService;
import io.vertx.core.Future;
import io.vertx.ext.web.RoutingContext;
import java.time.Duration;

class ContinueHandler extends EndpointHandler {

  private static final Duration SESSION_LIFETIME = Duration.ofDays(30);
  private static final String SIGN_IN_NOT_FOUND = "The sign-in has expired, or another browser started it. Start again from the"
      + " application.";

  private final SignInService signIns;
  private final SessionService sessions;
  private final AuthorizationCodeService codes;

  ContinueHandler(SignInService signIns, SessionService sessions, AuthorizationCodeService codes) {
    this.signIns = signIns;
    this.sessions = sessions;
    this.codes = codes;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    BrowserCookies cookies = new BrowserCookies(context);
    Secret browserSecret = cookies.find(BrowserCookies.FLOW).orElseThrow(() -> new ErrorPageException(SIGN_IN_NOT_FOUND));
    Secret sessionSecret = Secret.create();
    Secret completionCode = new Secret(readParameter(context, "completion_code"));
    return signIns.complete(readParameter(context, "flow"), browserSecret, completionCode).compose(match -> {
      SignIn signIn = match.orElseThrow(() -> new ErrorPageException(SIGN_IN_NOT_FOUND));
      return sessions.setCookie(signIn.session().getId(), sessionSecret).compose(_ -> codes.issue(signIn.request(), signIn
          .session()));
    }).compose(response -> {
      cookies.add(BrowserCookies.SESSION, sessionSecret, SESSION_LIFETIME);
      return redirect(context, response.toURI().toString());
    });
  }
}
