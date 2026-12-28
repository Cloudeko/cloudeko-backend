package dev.cloudeko.backend.impl;

import io.vertx.core.internal.VertxBootstrap;
import io.vertx.core.spi.VertxServiceProvider;
import io.vertx.core.spi.context.storage.ContextLocal;
import io.vertx.ext.auth.User;

public class UserLocal implements VertxServiceProvider {

  static final ContextLocal<User> USER = ContextLocal.registerLocal(User.class);

  @Override
  public void init(VertxBootstrap builder) {
  }
}
