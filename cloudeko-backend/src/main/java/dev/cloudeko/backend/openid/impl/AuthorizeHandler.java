package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.AuthorizationErrorResponse;
import com.nimbusds.oauth2.sdk.AuthorizationRequest;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.ResponseMode;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.id.Issuer;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallenge;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.openid.connect.sdk.OIDCError;
import com.nimbusds.openid.connect.sdk.Prompt;
import dev.cloudeko.backend.account.internal.Secret;
import dev.cloudeko.backend.account.internal.Session;
import dev.cloudeko.backend.account.internal.SessionService;
import dev.cloudeko.backend.openid.internal.AuthorizationCodeService;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import dev.cloudeko.backend.signin.internal.SignInRequest;
import dev.cloudeko.backend.signin.internal.SignInService;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import io.vertx.core.Future;
import io.vertx.core.MultiMap;
import io.vertx.ext.web.RoutingContext;
import io.vertx.grpc.server.StatusException;
import java.net.URI;
import java.time.Duration;
import java.time.InstantSource;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

class AuthorizeHandler extends EndpointHandler {

  private static final Pattern CODE_CHALLENGE = Pattern.compile("[A-Za-z0-9_-]{43}");
  private static final Pattern SECONDS = Pattern.compile("[0-9]{1,9}");
  private static final Duration FLOW_LIFETIME = Duration.ofHours(1);

  private final ClientApplicationService clients;
  private final SignInService signIns;
  private final SessionService sessions;
  private final AccessTokenService accessTokens;
  private final AuthorizationCodeService codes;
  private final InstantSource clock;
  private final Issuer issuer;
  private final String loginUrl;

  AuthorizeHandler(ClientApplicationService clients, SignInService signIns, SessionService sessions,
      AccessTokenService accessTokens, AuthorizationCodeService codes, InstantSource clock, String issuer, String loginUrl) {
    this.clients = clients;
    this.signIns = signIns;
    this.sessions = sessions;
    this.accessTokens = accessTokens;
    this.codes = codes;
    this.clock = clock;
    this.issuer = new Issuer(issuer);
    this.loginUrl = loginUrl;
  }

  @Override
  protected Future<Void> respond(RoutingContext context) {
    MultiMap parameters = context.request().params();
    if (parameters.getAll("client_id").size() != 1 || parameters.getAll("redirect_uri").size() != 1) {
      throw new ErrorPageException("The request has no client ID or no redirect URI.");
    }
    String redirectUrl = parameters.get("redirect_uri");
    return clients.find(parameters.get("client_id")).compose(entity -> {
      ClientApplicationEntity client = entity.filter(application -> application.getRedirectUrlsList().contains(redirectUrl))
          .orElseThrow(
              () -> new ErrorPageException("No client application is registered with this client ID and redirect URI."));
      return Future.succeededFuture().compose(_ -> authorize(context, client, redirectUrl)).recover(
          failure -> failure instanceof OAuthException oauth
              ? redirect(context, new AuthorizationErrorResponse(URI.create(redirectUrl), oauth.getError(), State.parse(
                  parameters.get("state")), issuer, ResponseMode.QUERY).toURI().toString())
              : Future.failedFuture(failure));
    });
  }

  private Future<Void> authorize(RoutingContext context, ClientApplicationEntity client, String redirectUrl) {
    AuthorizationRequest authorization = readAuthorization(context);
    checkSupported(authorization);
    SignInRequest request = new SignInRequest(client.getId(), redirectUrl, readScope(authorization, client), readParameter(
        context, "state"), readParameter(context, "nonce"), authorization.getCodeChallenge().getValue());
    Prompt prompt = Objects.requireNonNullElse(authorization.getPrompt(), new Prompt());
    return findSession(context, prompt, readMaxAge(context)).compose(session -> {
      if (session.isPresent()) {
        return codes.issue(request, session.get()).compose(response -> redirect(context, response.toURI().toString()));
      }
      if (prompt.contains(Prompt.Type.NONE)) {
        throw new OAuthException(OIDCError.LOGIN_REQUIRED);
      }
      BrowserCookies cookies = new BrowserCookies(context);
      Secret secret = cookies.find(BrowserCookies.FLOW).orElseGet(Secret::create);
      cookies.add(BrowserCookies.FLOW, secret, FLOW_LIFETIME);
      return signIns.start(request, secret).compose(flow -> redirect(context, loginUrl + "?flow=" + flow));
    });
  }

  private AuthorizationRequest readAuthorization(RoutingContext context) {
    if (!readParameter(context, "request").isEmpty()) {
      throw new OAuthException(OAuth2Error.REQUEST_NOT_SUPPORTED);
    }
    if (!readParameter(context, "request_uri").isEmpty()) {
      throw new OAuthException(OAuth2Error.REQUEST_URI_NOT_SUPPORTED);
    }
    try {
      return AuthorizationRequest.parse(readParameters(context));
    } catch (ParseException failure) {
      throw new OAuthException(failure);
    }
  }

  private void checkSupported(AuthorizationRequest authorization) {
    if (!authorization.getResponseType().equals(ResponseType.CODE)) {
      throw new OAuthException(OAuth2Error.UNSUPPORTED_RESPONSE_TYPE.setDescription("Parameter 'response_type' must be"
          + " 'code'."));
    }
    if (authorization.getResponseMode() != null && !authorization.getResponseMode().equals(ResponseMode.QUERY)) {
      throw new OAuthException(OAuth2Error.INVALID_REQUEST.setDescription("Parameter 'response_mode' must be 'query'."));
    }
    CodeChallenge challenge = authorization.getCodeChallenge();
    if (challenge == null || !CODE_CHALLENGE.matcher(challenge.getValue()).matches() || !CodeChallengeMethod.S256.equals(
        authorization.getCodeChallengeMethod())) {
      throw new OAuthException(OAuth2Error.INVALID_REQUEST.setDescription("PKCE is required: 'code_challenge' with the"
          + " method 'S256'."));
    }
  }

  private String readScope(AuthorizationRequest authorization, ClientApplicationEntity client) {
    if (authorization.getScope() == null) {
      return "";
    }
    if (!client.getScopesList().containsAll(authorization.getScope().toStringList())) {
      throw new OAuthException(OAuth2Error.INVALID_SCOPE.setDescription("The client application is not allowed to request"
          + " one of the scopes."));
    }
    return authorization.getScope().toString();
  }

  private Optional<Duration> readMaxAge(RoutingContext context) {
    String maxAge = readParameter(context, "max_age");
    if (maxAge.isEmpty()) {
      return Optional.empty();
    }
    if (!SECONDS.matcher(maxAge).matches()) {
      throw new OAuthException(OAuth2Error.INVALID_REQUEST.setDescription("Parameter 'max_age' must be a number of"
          + " seconds."));
    }
    return Optional.of(Duration.ofSeconds(Long.parseLong(maxAge)));
  }

  private Future<Optional<Session>> findSession(RoutingContext context, Prompt prompt, Optional<Duration> maxAge) {
    Optional<Secret> secret = new BrowserCookies(context).find(BrowserCookies.SESSION);
    if (secret.isEmpty() || prompt.contains(Prompt.Type.LOGIN) || prompt.contains(
        Prompt.Type.SELECT_ACCOUNT)) {
      return Future.succeededFuture(Optional.empty());
    }
    return sessions.findByCookie(secret.get()).compose(session -> session.isEmpty()
        ? Future.succeededFuture(Optional.empty())
        : accessTokens.getSession(session.get().getId()).map(Optional::of).recover(
            failure -> failure instanceof StatusException
                ? Future.succeededFuture(Optional.empty())
                : Future.failedFuture(failure)))
        .map(session -> session.filter(value -> maxAge.isEmpty() || !value.getSignInTime().plus(maxAge
            .get()).isBefore(clock.instant())));
  }
}
