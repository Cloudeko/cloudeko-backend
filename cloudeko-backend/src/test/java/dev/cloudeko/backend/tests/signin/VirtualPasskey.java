package dev.cloudeko.backend.tests.signin;

import com.webauthn4j.data.AttestationConveyancePreference;
import com.webauthn4j.data.AuthenticatorAssertionResponse;
import com.webauthn4j.data.AuthenticatorAttestationResponse;
import com.webauthn4j.data.AuthenticatorSelectionCriteria;
import com.webauthn4j.data.PublicKeyCredential;
import com.webauthn4j.data.PublicKeyCredentialCreationOptions;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialRequestOptions;
import com.webauthn4j.data.PublicKeyCredentialRpEntity;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.PublicKeyCredentialUserEntity;
import com.webauthn4j.data.ResidentKeyRequirement;
import com.webauthn4j.data.UserVerificationRequirement;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.data.extension.client.AuthenticationExtensionClientOutput;
import com.webauthn4j.data.extension.client.RegistrationExtensionClientOutput;
import com.webauthn4j.test.authenticator.webauthn.NoneAttestationAuthenticator;
import com.webauthn4j.test.authenticator.webauthn.WebAuthnAuthenticatorAdaptor;
import com.webauthn4j.test.client.ClientPlatform;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.Base64;
import java.util.List;

class VirtualPasskey {

  private final ClientPlatform browser;

  VirtualPasskey(String origin) {
    browser = new ClientPlatform(new Origin(origin), new WebAuthnAuthenticatorAdaptor(
        new NoneAttestationAuthenticator()));
  }

  String create(String text) {
    JsonObject options = new JsonObject(text);
    JsonObject party = options.getJsonObject("rp");
    JsonObject user = options.getJsonObject("user");
    PublicKeyCredential<AuthenticatorAttestationResponse, RegistrationExtensionClientOutput> credential = browser
        .create(new PublicKeyCredentialCreationOptions(new PublicKeyCredentialRpEntity(party
            .getString("id"), party.getString("name")), new PublicKeyCredentialUserEntity(decode(user.getString("id")),
                user
                    .getString("name"),
                user.getString("displayName")),
            new DefaultChallenge(decode(options.getString(
                "challenge"))),
            List.of(new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY,
                COSEAlgorithmIdentifier.ES256)),
            options.getLong("timeout"), List.of(),
            new AuthenticatorSelectionCriteria(null, ResidentKeyRequirement.PREFERRED,
                UserVerificationRequirement.PREFERRED),
            AttestationConveyancePreference.NONE, null));
    return toJson(credential.getRawId(), new JsonObject().put("clientDataJSON", encode(credential.getResponse()
        .getClientDataJSON())).put("attestationObject", encode(credential.getResponse().getAttestationObject())).put(
            "transports", new JsonArray()));
  }

  String use(String text) {
    JsonObject options = new JsonObject(text);
    PublicKeyCredential<AuthenticatorAssertionResponse, AuthenticationExtensionClientOutput> credential = browser
        .get(new PublicKeyCredentialRequestOptions(new DefaultChallenge(decode(options.getString(
            "challenge"))), options.getLong("timeout"), options.getString("rpId"), List.of(),
            UserVerificationRequirement.PREFERRED, null));
    JsonObject response = new JsonObject().put("clientDataJSON", encode(credential.getResponse().getClientDataJSON()))
        .put("authenticatorData", encode(credential.getResponse().getAuthenticatorData())).put("signature", encode(
            credential.getResponse().getSignature()));
    if (credential.getResponse().getUserHandle() != null) {
      response.put("userHandle", encode(credential.getResponse().getUserHandle()));
    }
    return toJson(credential.getRawId(), response);
  }

  private String toJson(byte[] id, JsonObject response) {
    return new JsonObject().put("id", encode(id)).put("rawId", encode(id)).put("type", "public-key").put("response",
        response).put("clientExtensionResults", new JsonObject()).encode();
  }

  private byte[] decode(String text) {
    return Base64.getUrlDecoder().decode(text);
  }

  private String encode(byte[] bytes) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}
