package dev.cloudeko.backend.openid.impl;

import com.google.common.html.HtmlEscapers;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.openid.internal.DeviceAuthorizationService;
import dev.cloudeko.backend.signin.internal.SignInRequest.DeviceSignIn;
import dev.cloudeko.backend.signin.internal.SignInService;
import dev.cloudeko.backend.storage.v1.DeviceAuthorizationEntity;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.vertx.core.Future;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.RoutingContext;

class DeviceHandler extends EndpointHandler {

  private static final String CODE_FORM = """
      <p>%s</p>
      <form>
        <input name="user_code" aria-label="Code" placeholder="XXXX-XXXX" maxlength="20" autocomplete="off" required autofocus>
        <button>Continue</button>
      </form>""";
  private static final String CONFIRMATION_FORM = """
      <p>Continue only if you started this sign-in, and your device shows this code:</p>
      <strong>%1$s</strong>
      <form method="post">
        <input type="hidden" name="user_code" value="%1$s">
        <button>Continue</button>
      </form>""";

  private final ClientApplicationService clients;
  private final DeviceAuthorizationService devices;
  private final SignInService signIns;
  private final String loginUrl;

  DeviceHandler(ClientApplicationService clients, DeviceAuthorizationService devices, SignInService signIns, String loginUrl) {
    this.clients = clients;
    this.devices = devices;
    this.signIns = signIns;
    this.loginUrl = loginUrl;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    String userCode = readParameter(context, "user_code");
    if (userCode.isEmpty()) {
      return sendCodeForm(context, HttpResponseStatus.OK, "Enter the code that your device shows.");
    }
    return devices.find(userCode).compose(device -> {
      if (device.isEmpty()) {
        return sendCodeForm(context, HttpResponseStatus.BAD_REQUEST, "The code is wrong or has expired. Check it, or start"
            + " again on your device.");
      }
      return context.request().method().equals(HttpMethod.POST)
          ? start(context, device.get())
          : sendConfirmationForm(context, device.get());
    });
  }

  private Future<Void> sendCodeForm(RoutingContext context, HttpResponseStatus status, String text) {
    return sendPage(context.response(), status, "Sign in to a device", CODE_FORM.formatted(text));
  }

  private Future<Void> sendConfirmationForm(RoutingContext context, DeviceAuthorizationEntity device) {
    return clients.find(device.getClient()).compose(match -> {
      String name = match.map(client -> client.getDisplayName().isEmpty() ? client.getId() : client.getDisplayName())
          .orElseThrow(() -> new ErrorPageException("The application does not exist anymore."));
      new BrowserCookies(context).renewFlowSecret();
      return sendPage(context.response(), HttpResponseStatus.OK, "Sign in to " + HtmlEscapers.htmlEscaper().escape(name) + "?",
          CONFIRMATION_FORM
              .formatted(device.getUserCode()));
    });
  }

  /**
   * Starts the sign-in after the person has confirmed the code. A form on another site cannot do this, because the browser
   * sends the cookie only with a form of this page.
   */
  private Future<Void> start(RoutingContext context, DeviceAuthorizationEntity device) {
    BrowserCookies cookies = new BrowserCookies(context);
    if (cookies.find(BrowserCookies.FLOW).isEmpty()) {
      throw new ErrorPageException("The browser sent no cookie. Allow cookies for this page, and start again.");
    }
    return signIns.start(new DeviceSignIn(device.getClient(), device.getScope(), device.getUserCode()), cookies
        .renewFlowSecret()).compose(flow -> redirect(context, loginUrl + "?flow=" + flow));
  }
}
