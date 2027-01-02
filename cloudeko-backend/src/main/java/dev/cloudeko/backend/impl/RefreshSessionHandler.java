package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.RefreshSessionRequest;
import dev.cloudeko.backend.api.v1.Tokens;
import dev.cloudeko.backend.signin.internal.AccessTokenService;
import io.vertx.core.Future;

class RefreshSessionHandler extends UnaryHandler<RefreshSessionRequest, Tokens> {

  private final AccessTokenService accessTokens;

  RefreshSessionHandler(AccessTokenService accessTokens) {
    this.accessTokens = accessTokens;
  }

  @Override
  protected Future<Tokens> respond(RefreshSessionRequest request) {
    return accessTokens.refresh(request.getRefreshToken(), request.getDevice());
  }
}
