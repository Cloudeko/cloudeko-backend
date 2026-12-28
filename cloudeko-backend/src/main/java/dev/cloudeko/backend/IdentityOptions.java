package dev.cloudeko.backend;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * How people sign in to the accounts of a {@link BackendService}, and who issues their tokens.
 *
 * <p>
 * People sign in on a page of the application, which the login URL names. They can use a password, a passkey, or their
 * account at an identity provider. For example, the following options let people also sign in with Google:
 *
 * <pre>{@code
 * IdentityOptions identity = new IdentityOptions()
 *     .setIssuer("https://auth.example.com")
 *     .setLoginUrl("https://console.example.com/login")
 *     .setRelyingParty(new RelyingPartyOptions()
 *         .setId("example.com")
 *         .setName("Example")
 *         .setOrigins(List.of("https://console.example.com")))
 *     .setProviders(List.of(new IdentityProviderOptions()
 *         .setName("google")
 *         .setClientId(clientId)
 *         .setClientSecret(clientSecret)
 *         .setAuthorizationUrl("https://accounts.google.com/o/oauth2/v2/auth")
 *         .setTokenUrl("https://oauth2.googleapis.com/token")
 *         .setUserInfoUrl("https://openidconnect.googleapis.com/v1/userinfo")
 *         .setScopes(List.of("openid", "email"))));
 * }</pre>
 *
 * <p>
 * Every option is required, except the identity providers.
 *
 * @see IdentityProviderOptions
 */
@DataObject
@JsonGen(publicConverter = false)
public class IdentityOptions {

  static final Pattern URL = Pattern.compile("(https://([\\w.-]+|\\[[\\da-fA-F:]+])|http://(localhost|127\\.0\\.0\\.1))"
      + "(:\\d+)?(/[\\w.~%!$&'()*+,;=:@-]+)*");

  private String issuer;
  private String loginUrl;
  private RelyingPartyOptions relyingParty;
  private List<IdentityProviderOptions> providers = new ArrayList<>();

  public IdentityOptions() {
  }

  public IdentityOptions(IdentityOptions options) {
    issuer = options.issuer;
    loginUrl = options.loginUrl;
    relyingParty = options.relyingParty == null ? null : new RelyingPartyOptions(options.relyingParty);
    options.providers.forEach(provider -> providers.add(new IdentityProviderOptions(provider)));
  }

  public IdentityOptions(JsonObject json) {
    this();
    IdentityOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the issuer, or {@code null} when it is not set
   */
  public String getIssuer() {
    return issuer;
  }

  /**
   * Set the issuer, which is the public URL of the HTTP address. Every token has it in the claim {@code iss}. This
   * option is required.
   *
   * @param issuer the URL, such as {@code https://auth.example.com}
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityOptions setIssuer(String issuer) {
    if (issuer == null || !URL.matcher(issuer).matches()) {
      throw new IllegalArgumentException(
          "Field 'identity.issuer' must be an 'https' URL without a user, a query, a fragment or a slash"
              + " at the end. Only 'localhost' and '127.0.0.1' can use 'http'.");
    }
    this.issuer = issuer;
    return this;
  }

  /**
   * @return the URL of the login page, or {@code null} when it is not set
   */
  public String getLoginUrl() {
    return loginUrl;
  }

  /**
   * Set the URL of the login page, which is part of the application. When someone signs in to a client application, the
   * service sends the browser to this page and adds the id of the flow as the query parameter {@code flow}. This option
   * is required.
   *
   * @param loginUrl the URL, such as {@code https://console.example.com/login}
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityOptions setLoginUrl(String loginUrl) {
    if (loginUrl == null || !URL.matcher(loginUrl).matches()) {
      throw new IllegalArgumentException(
          "Field 'identity.loginUrl' must be an 'https' URL without a user, a query, a fragment or a slash"
              + " at the end. Only 'localhost' and '127.0.0.1' can use 'http'.");
    }
    this.loginUrl = loginUrl;
    return this;
  }

  /**
   * @return the relying party, or {@code null} when it is not set
   */
  public RelyingPartyOptions getRelyingParty() {
    return relyingParty;
  }

  /**
   * Set the relying party, which is the website that passkeys belong to. This option is required.
   *
   * @param relyingParty the options of the relying party
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityOptions setRelyingParty(RelyingPartyOptions relyingParty) {
    if (relyingParty == null) {
      throw new IllegalArgumentException("Field 'identity.relyingParty' must not be null.");
    }
    JsonObject fields = relyingParty.toJson();
    for (String field : List.of("id", "name", "origins")) {
      if (!fields.containsKey(field)) {
        throw new IllegalArgumentException("Field 'identity.relyingParty." + field + "' is missing.");
      }
    }
    this.relyingParty = relyingParty;
    return this;
  }

  /**
   * @return the identity providers
   */
  public List<IdentityProviderOptions> getProviders() {
    return providers;
  }

  /**
   * Set the identity providers that people can sign in with, such as Google. There are none by default.
   *
   * @param providers the options of the identity providers, whose names must differ
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityOptions setProviders(List<IdentityProviderOptions> providers) {
    Set<String> names = new HashSet<>();
    for (IdentityProviderOptions provider : providers) {
      JsonObject fields = provider.toJson();
      for (String field : List.of("name", "clientId", "clientSecret", "authorizationUrl", "tokenUrl", "userInfoUrl")) {
        if (!fields.containsKey(field)) {
          throw new IllegalArgumentException("Field 'identity.providers." + field + "' is missing.");
        }
      }
      if (!names.add(provider.getName())) {
        throw new IllegalArgumentException("Provider '" + provider.getName() + "' is given twice.");
      }
    }
    this.providers = providers;
    return this;
  }

  /**
   * @return the options as JSON, including the secrets of the identity providers
   */
  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    IdentityOptionsConverter.toJson(this, json);
    return json;
  }
}
