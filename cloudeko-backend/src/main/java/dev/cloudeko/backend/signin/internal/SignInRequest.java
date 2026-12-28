package dev.cloudeko.backend.signin.internal;

/**
 * A sign-in that a client application has requested from its browser with OpenID Connect. The request is valid: the
 * client application is registered with this redirect URL and is allowed to request the scope.
 */
public record SignInRequest(String client, String redirectUrl, String scope, String state, String nonce,
    String codeChallenge) {
}
