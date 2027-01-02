package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.AuthenticationFlow;
import dev.cloudeko.backend.api.v1.AuthenticationServiceGrpcClient;
import dev.cloudeko.backend.api.v1.Challenge;
import dev.cloudeko.backend.api.v1.CodeAnswer;
import dev.cloudeko.backend.api.v1.ContinueFlowRequest;
import dev.cloudeko.backend.api.v1.Delivery;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.backend.api.v1.IdentifierAnswer;
import dev.cloudeko.backend.api.v1.PasskeyAnswer;
import dev.cloudeko.backend.api.v1.PasswordAnswer;
import dev.cloudeko.backend.api.v1.ProviderAnswer;
import dev.cloudeko.backend.api.v1.Tokens;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Objects;

/**
 * A sign-in that is in progress.
 *
 * <p>
 * Signing in can need several steps, such as a password followed by a code from an authenticator app.
 * {@link FlowCollection#start(String)} starts a flow. From then on, the application repeats two things until the
 * {@linkplain #getStatus() status} is {@code COMPLETE}:
 *
 * <ol>
 * <li>It reads the {@linkplain #getChallenges() challenges}, which list the methods that the person can use for this
 * step, and asks the person for one of them.
 * <li>It passes what the person entered to the method for it, such as {@link #password(String, String) password} or
 * {@link #totp(String) totp}. This returns the flow at its next step.
 * </ol>
 *
 * <p>
 * The following example signs in an account that has an authenticator app:
 *
 * <pre>{@code
 * authentication.flows().start("sign-in")
 *     .compose(flow -> flow.password("anne", password))
 *     .compose(flow -> flow.totp(code))
 *     .onSuccess(flow -> System.out.println("Session " + flow.getTokens().getSession()));
 * }</pre>
 *
 * <p>
 * In a web application, each step is a separate request. The login page keeps the {@linkplain #getId() id}, and the
 * server reads the flow again with {@link FlowReference#get()}.
 *
 * <p>
 * Flows are also used to change how a person signs in, for example to set a new password or to add a passkey.
 * {@link FlowCollection#start(String, String)} lists these flows.
 *
 * <h2><a id="failures">Failures</a></h2>
 *
 * <p>
 * The methods that continue a flow all fail in the same way, with a {@link BackendException}:
 *
 * <ul>
 * <li>{@code PERMISSION_DENIED} when the password or the code is wrong. The person can try again with the same flow. An
 * unknown username fails like a wrong password, so that nobody can find out which accounts exist.
 * <li>{@code RESOURCE_EXHAUSTED} after 5 wrong attempts. The person must start a new flow.
 * <li>{@code INVALID_ARGUMENT} when the current step does not offer this method.
 * <li>{@code FAILED_PRECONDITION} when the account cannot sign in, for example because it is disabled.
 * <li>{@code ABORTED} when the flow has moved on to another step since this object was returned.
 * <li>{@code NOT_FOUND} when the flow has expired, 15 min after it was started.
 * </ul>
 *
 * <p>
 * A {@code Flow} is immutable. Continuing it returns a new object for the next step.
 */
public class Flow {

  private final Backend backend;
  private final AuthenticationFlow flow;
  private final String accessToken;
  private final Device device;

  Flow(Backend backend, AuthenticationFlow flow, String accessToken, Device device) {
    this.backend = backend;
    this.flow = flow;
    this.accessToken = accessToken;
    this.device = device;
  }

  /**
   * Returns the id of this flow, which stays the same at every step.
   *
   * @return the id
   * @see Authentication#flow(String)
   */
  public String getId() {
    return flow.getId();
  }

  /**
   * Returns what this flow needs next:
   *
   * <ul>
   * <li>{@code NEEDS_FIRST_FACTOR}: a password, a passkey, or an account at an identity provider. In a flow that
   * recovers a password, it is the code that the application sent
   * <li>{@code NEEDS_SECOND_FACTOR}: a second factor, such as a code from an authenticator app
   * <li>{@code NEEDS_NEW_PASSWORD}: a new password
   * <li>{@code NEEDS_NEW_FACTOR}: the factor that the person is adding, such as a passkey
   * <li>{@code COMPLETE}: nothing
   * </ul>
   *
   * @return the status
   */
  public AuthenticationFlow.Status getStatus() {
    return flow.getStatus();
  }

  /**
   * Returns the methods that the person can use for this step. A challenge also has what the page needs for its method,
   * such as the options for a passkey or the URL of an identity provider.
   *
   * @return the challenges, or an empty list when the flow is complete
   */
  public List<Challenge> getChallenges() {
    return flow.getChallengesList();
  }

  /**
   * Returns the codes that the application must send to the person, for example by email. Only the flow that
   * {@link #sendCode(String)} returns has them. Never send a code to the browser, because it proves that the person can
   * read the messages of this address.
   *
   * @return the codes with their recipients, or an empty list
   */
  public List<Delivery> getDeliveries() {
    return flow.getDeliveriesList();
  }

  /**
   * Returns the name of the client application that the person is signing in to, such as {@code Grafana}. The login
   * page can show it.
   *
   * @return the name, or an empty string when the person is signing in to this application
   */
  public String getClientName() {
    return flow.getClientName();
  }

  /**
   * Returns this flow with the device of the person. The session that the sign-in creates stores the device, so that the
   * person can later recognize it in the list of {@link AccountReference#sessions()}.
   *
   * <p>
   * The backend does not see the browser, so the application passes the values on:
   *
   * <pre>{@code
   * Device device = Device.newBuilder()
   *     .setAddress(request.remoteAddress().hostAddress())
   *     .setUserAgent(Objects.requireNonNullElse(request.getHeader("User-Agent"), ""))
   *     .build();
   * authentication.flow(id).get()
   *     .compose(flow -> flow.withDevice(device).password("anne", password));
   * }</pre>
   *
   * <p>
   * The flow that the next step returns has the same device. A flow that is read again with {@link FlowReference#get()}
   * has none.
   *
   * @param device the IP address and the user agent of the browser. Each value is cut to 500 characters
   * @return a flow at the same step, with this device
   */
  public Flow withDevice(Device device) {
    return new Flow(backend, flow, accessToken, Objects.requireNonNull(device, "device"));
  }

  /**
   * Continues with only the username, before the person proves who they are. A passkey needs this step first, because
   * its options depend on the account. The challenges of the returned flow have these options.
   *
   * @param identifier the username or the email address
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   */
  public Future<Flow> identify(String identifier) {
    return continueFlow(
        ContinueFlowRequest.newBuilder().setIdentifier(IdentifierAnswer.newBuilder().setIdentifier(identifier)));
  }

  /**
   * Continues with a username and a password.
   *
   * @param identifier the username or the email address
   * @param password the password
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   */
  public Future<Flow> password(String identifier, String password) {
    return continueFlow(ContinueFlowRequest.newBuilder().setPassword(PasswordAnswer.newBuilder().setIdentifier(identifier)
        .setPassword(password)));
  }

  /**
   * Continues with a password, when the account is already known. This is the case after {@link #identify(String)}, and
   * in every flow of a person who is signed in.
   *
   * @param password the password
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   */
  public Future<Flow> password(String password) {
    return password("", password);
  }

  /**
   * Continues with a code from an authenticator app.
   *
   * @param code the code that the app shows
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   */
  public Future<Flow> totp(String code) {
    return continueFlow(ContinueFlowRequest.newBuilder().setTotp(CodeAnswer.newBuilder().setCode(code)));
  }

  /**
   * Continues with a passkey.
   *
   * @param credential the credential that the browser returned from {@code navigator.credentials.get()}, or from
   * {@code navigator.credentials.create()} when the person is adding a passkey
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   */
  public Future<Flow> passkey(JsonObject credential) {
    return continueFlow(ContinueFlowRequest.newBuilder().setPasskey(PasskeyAnswer.newBuilder().setCredential(credential
        .encode())));
  }

  /**
   * Continues with a recovery code in place of a code from an authenticator app. Each recovery code works once.
   *
   * @param code the recovery code
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   */
  public Future<Flow> recoveryCode(String code) {
    return continueFlow(ContinueFlowRequest.newBuilder().setRecoveryCode(CodeAnswer.newBuilder().setCode(code)));
  }

  /**
   * Continues with an account at an identity provider, such as Google.
   *
   * <p>
   * The challenge for a provider has the URL where the person signs in. Afterwards the browser returns to the login
   * page, and the URL of the page has the three parameters of this method.
   *
   * @param provider the parameter {@code provider}
   * @param code the parameter {@code code}
   * @param state the parameter {@code state}
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   */
  public Future<Flow> provider(String provider, String code, String state) {
    return continueFlow(ContinueFlowRequest.newBuilder().setProvider(ProviderAnswer.newBuilder().setProvider(provider).setCode(
        code).setState(state)));
  }

  /**
   * Requests a code to recover a password. The backend does not send the code itself. The returned flow has it in
   * {@link #getDeliveries()}, and the application sends it. The person then enters it, and the flow continues with
   * {@link #code(String)}.
   *
   * <p>
   * When no account matches, the returned flow has no deliveries. The page must look the same in both cases, so that
   * nobody can find out which accounts exist.
   *
   * @param identifier the username or the email address
   * @return a future that completes with the flow, or {@linkplain ##failures fails}
   */
  public Future<Flow> sendCode(String identifier) {
    return continueFlow(ContinueFlowRequest.newBuilder().setSendCode(IdentifierAnswer.newBuilder().setIdentifier(identifier)));
  }

  /**
   * Continues with the code that the application sent to the person.
   *
   * @param code the code
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   * @see #sendCode(String)
   */
  public Future<Flow> code(String code) {
    return continueFlow(ContinueFlowRequest.newBuilder().setCode(CodeAnswer.newBuilder().setCode(code)));
  }

  /**
   * Sets the new password of the account. The flow needs it when its status is {@code NEEDS_NEW_PASSWORD}.
   *
   * @param password the new password, with 8 to 128 characters
   * @return a future that completes with the flow at its next step, or {@linkplain ##failures fails}
   */
  public Future<Flow> newPassword(String password) {
    return continueFlow(ContinueFlowRequest.newBuilder().setNewPassword(PasswordAnswer.newBuilder().setPassword(password)));
  }

  /**
   * Returns the tokens of the new session. Only the last step of a {@code sign-in} flow has them, and only in the
   * object that the step returned. When the person signs in to a client application on another device, that device gets
   * the tokens, and this method returns {@code null}.
   *
   * @return the tokens, or {@code null} at every other step and in every other flow
   */
  public Tokens getTokens() {
    return flow.hasTokens() ? flow.getTokens() : null;
  }

  /**
   * Returns the URL that the browser must open when the person signs in to a client application. Only the last step has
   * it, and only in the object that the step returned.
   *
   * @return the URL, or an empty string at every other step and when there is no client application
   */
  public String getRedirectUrl() {
    return flow.getRedirectUrl();
  }

  /**
   * Returns the new recovery codes. Only the last step of an {@code add-recovery-codes} flow has them. The backend
   * cannot show them again, so the page must ask the person to store them.
   *
   * @return the codes, or an empty list at every other step and in every other flow
   */
  public List<String> getRecoveryCodes() {
    return flow.getRecoveryCodesList();
  }

  private Future<Flow> continueFlow(ContinueFlowRequest.Builder request) {
    return backend.send(AuthenticationServiceGrpcClient.ContinueFlow, request.setId(flow.getId()).setRevision(flow
        .getRevision()).setAccessToken(accessToken).setDevice(device).build()).map(next -> new Flow(backend, next, accessToken,
            device));
  }
}
