package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.SignOutRequest;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import io.vertx.core.Future;

class SignOutHandler extends UnaryHandler<SignOutRequest, Empty> {

  private final AccessTokenService accessTokens;

  SignOutHandler(AccessTokenService accessTokens) {
    this.accessTokens = accessTokens;
  }

  @Override
  protected Future<Empty> respond(SignOutRequest request) {
    return accessTokens.signOut(request.getAccessToken()).map(Empty.getDefaultInstance());
  }
}
