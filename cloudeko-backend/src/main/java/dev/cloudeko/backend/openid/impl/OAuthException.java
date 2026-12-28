package dev.cloudeko.backend.openid.impl;

import com.nimbusds.oauth2.sdk.ErrorObject;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.ParseException;
import java.util.Objects;

class OAuthException extends RuntimeException {

  private final ErrorObject error;

  OAuthException(ErrorObject error) {
    super(error.getDescription());
    this.error = error;
  }

  OAuthException(ParseException failure) {
    this(Objects.requireNonNullElse(failure.getErrorObject(), OAuth2Error.INVALID_REQUEST));
  }

  ErrorObject getError() {
    return error;
  }
}
