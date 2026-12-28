package dev.cloudeko.backend;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * An identity provider that people can sign in with, such as Google. It must support OAuth 2.0.
 *
 * <p>
 * The service must first be registered as a client at the provider. The redirect URI to enter there is
 * {@code <ISSUER>/callback/<NAME>}, with the issuer of the service and the name of this provider. The provider then
 * shows the client ID and the client secret.
 *
 * <p>
 * Every option is required, except the scopes.
 */
@DataObject
@JsonGen(publicConverter = false)
public class IdentityProviderOptions {

  private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

  private String name;
  private String clientId;
  private String clientSecret;
  private String authorizationUrl;
  private String tokenUrl;
  private String userInfoUrl;
  private List<String> scopes = new ArrayList<>();

  public IdentityProviderOptions() {
  }

  public IdentityProviderOptions(IdentityProviderOptions options) {
    name = options.name;
    clientId = options.clientId;
    clientSecret = options.clientSecret;
    authorizationUrl = options.authorizationUrl;
    tokenUrl = options.tokenUrl;
    userInfoUrl = options.userInfoUrl;
    scopes = new ArrayList<>(options.scopes);
  }

  public IdentityProviderOptions(JsonObject json) {
    this();
    IdentityProviderOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the name, or {@code null} when it is not set
   */
  public String getName() {
    return name;
  }

  /**
   * Set the name of the provider, which is part of the redirect URI. It consists of lower-case letters, digits, and
   * single hyphens, and starts with a letter.
   *
   * @param name the name, such as {@code google}
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityProviderOptions setName(String name) {
    if (name == null || !NAME.matcher(name).matches()) {
      throw new IllegalArgumentException(
          "Field 'identity.providers.name' must be lower-case letters, digits and single hyphens,"
              + " and start with a letter.");
    }
    this.name = name;
    return this;
  }

  /**
   * @return the client ID, or {@code null} when it is not set
   */
  public String getClientId() {
    return clientId;
  }

  /**
   * Set the client ID that the provider issued.
   *
   * @param clientId the client ID
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityProviderOptions setClientId(String clientId) {
    if (clientId == null || clientId.isEmpty()) {
      throw new IllegalArgumentException("Field 'identity.providers.clientId' must not be empty.");
    }
    this.clientId = clientId;
    return this;
  }

  /**
   * @return the client secret, or {@code null} when it is not set
   */
  public String getClientSecret() {
    return clientSecret;
  }

  /**
   * Set the client secret that the provider issued.
   *
   * @param clientSecret the client secret
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityProviderOptions setClientSecret(String clientSecret) {
    if (clientSecret == null || clientSecret.isEmpty()) {
      throw new IllegalArgumentException("Field 'identity.providers.clientSecret' must not be empty.");
    }
    this.clientSecret = clientSecret;
    return this;
  }

  /**
   * @return the URL of the authorization endpoint, or {@code null} when it is not set
   */
  public String getAuthorizationUrl() {
    return authorizationUrl;
  }

  /**
   * Set the URL of the authorization endpoint, where people sign in.
   *
   * @param authorizationUrl the URL, such as {@code https://accounts.google.com/o/oauth2/v2/auth}
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityProviderOptions setAuthorizationUrl(String authorizationUrl) {
    if (authorizationUrl == null || !IdentityOptions.URL.matcher(authorizationUrl).matches()) {
      throw new IllegalArgumentException(
          "Field 'identity.providers.authorizationUrl' must be an 'https' URL without a user, a query, a fragment or a slash"
              + " at the end. Only 'localhost' and '127.0.0.1' can use 'http'.");
    }
    this.authorizationUrl = authorizationUrl;
    return this;
  }

  /**
   * @return the URL of the token endpoint, or {@code null} when it is not set
   */
  public String getTokenUrl() {
    return tokenUrl;
  }

  /**
   * Set the URL of the token endpoint, where the service exchanges a code for tokens.
   *
   * @param tokenUrl the URL, such as {@code https://oauth2.googleapis.com/token}
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityProviderOptions setTokenUrl(String tokenUrl) {
    if (tokenUrl == null || !IdentityOptions.URL.matcher(tokenUrl).matches()) {
      throw new IllegalArgumentException(
          "Field 'identity.providers.tokenUrl' must be an 'https' URL without a user, a query, a fragment or a slash"
              + " at the end. Only 'localhost' and '127.0.0.1' can use 'http'.");
    }
    this.tokenUrl = tokenUrl;
    return this;
  }

  /**
   * @return the URL of the user info endpoint, or {@code null} when it is not set
   */
  public String getUserInfoUrl() {
    return userInfoUrl;
  }

  /**
   * Set the URL of the user info endpoint, where the service reads who has signed in.
   *
   * @param userInfoUrl the URL, such as {@code https://openidconnect.googleapis.com/v1/userinfo}
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityProviderOptions setUserInfoUrl(String userInfoUrl) {
    if (userInfoUrl == null || !IdentityOptions.URL.matcher(userInfoUrl).matches()) {
      throw new IllegalArgumentException(
          "Field 'identity.providers.userInfoUrl' must be an 'https' URL without a user, a query, a fragment or a slash"
              + " at the end. Only 'localhost' and '127.0.0.1' can use 'http'.");
    }
    this.userInfoUrl = userInfoUrl;
    return this;
  }

  /**
   * @return the scopes
   */
  public List<String> getScopes() {
    return scopes;
  }

  /**
   * Set the scopes that the service requests from the provider. There are none by default.
   *
   * @param scopes the scopes, such as {@code openid} and {@code email}
   * @return a reference to this, so the API can be used fluently
   */
  public IdentityProviderOptions setScopes(List<String> scopes) {
    if (scopes == null) {
      throw new IllegalArgumentException("Field 'identity.providers.scopes' must not be null.");
    }
    this.scopes = scopes;
    return this;
  }

  /**
   * @return the options as JSON, including the client secret
   */
  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    IdentityProviderOptionsConverter.toJson(this, json);
    return json;
  }
}
