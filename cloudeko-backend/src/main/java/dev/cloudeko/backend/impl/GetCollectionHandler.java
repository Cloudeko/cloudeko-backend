package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.Collection;
import dev.cloudeko.backend.api.v1.GetCollectionRequest;
import dev.cloudeko.backend.migration.internal.CollectionService;
import io.vertx.core.Future;

class GetCollectionHandler extends UnaryHandler<GetCollectionRequest, Collection> {

  private final CollectionService collections;

  GetCollectionHandler(CollectionService collections) {
    this.collections = collections;
  }

  @Override
  protected Future<Collection> respond(GetCollectionRequest request) {
    return Future.succeededFuture(collections.get(request.getName()));
  }
}
