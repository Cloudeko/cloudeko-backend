package dev.cloudeko.backend;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * The website that passkeys belong to, which WebAuthn calls the relying party. A browser offers a passkey only on the
 * pages of this website. Every option is required.
 */
@DataObject
@JsonGen(publicConverter = false)
public class RelyingPartyOptions {

  private String id;
  private String name;
  private List<String> origins;

  public RelyingPartyOptions() {
  }

  public RelyingPartyOptions(RelyingPartyOptions options) {
    id = options.id;
    name = options.name;
    origins = options.origins == null ? null : List.copyOf(options.origins);
  }

  public RelyingPartyOptions(JsonObject json) {
    this();
    RelyingPartyOptionsConverter.fromJson(json, this);
  }

  /**
   * @return the domain, or {@code null} when it is not set
   */
  public String getId() {
    return id;
  }

  /**
   * Set the domain that passkeys belong to. They also work on its subdomains. After a change of the domain, the
   * existing passkeys do not work anymore.
   *
   * @param id the domain, such as {@code example.com}
   * @return a reference to this, so the API can be used fluently
   */
  public RelyingPartyOptions setId(String id) {
    if (id == null || id.isEmpty()) {
      throw new IllegalArgumentException("Field 'identity.relyingParty.id' must not be empty.");
    }
    this.id = id;
    return this;
  }

  /**
   * @return the name, or {@code null} when it is not set
   */
  public String getName() {
    return name;
  }

  /**
   * Set the name that the browser shows when someone adds a passkey.
   *
   * @param name the name
   * @return a reference to this, so the API can be used fluently
   */
  public RelyingPartyOptions setName(String name) {
    if (name == null || name.isEmpty()) {
      throw new IllegalArgumentException("Field 'identity.relyingParty.name' must not be empty.");
    }
    this.name = name;
    return this;
  }

  /**
   * @return the origins, or {@code null} when they are not set
   */
  public List<String> getOrigins() {
    return origins;
  }

  /**
   * Set the origins of the pages that use passkeys. There must be at least one.
   *
   * @param origins the origins, such as {@code https://console.example.com}
   * @return a reference to this, so the API can be used fluently
   */
  public RelyingPartyOptions setOrigins(List<String> origins) {
    if (origins == null || origins.isEmpty()) {
      throw new IllegalArgumentException("Field 'identity.relyingParty.origins' must not be empty.");
    }
    this.origins = origins;
    return this;
  }

  /**
   * @return the options as JSON
   */
  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    RelyingPartyOptionsConverter.toJson(this, json);
    return json;
  }
}
