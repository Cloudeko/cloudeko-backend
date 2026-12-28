package dev.cloudeko.backend.impl;

import dev.cloudeko.backend.api.v1.ListCollectionsRequest;
import dev.cloudeko.backend.api.v1.ListCollectionsResponse;
import dev.cloudeko.backend.migration.internal.CollectionService;
import io.vertx.core.Future;

class ListCollectionsHandler extends UnaryHandler<ListCollectionsRequest, ListCollectionsResponse> {

  private final CollectionService collections;

  ListCollectionsHandler(CollectionService collections) {
    this.collections = collections;
  }

  @Override
  protected Future<ListCollectionsResponse> respond(ListCollectionsRequest request) {
    return Future.succeededFuture(ListCollectionsResponse.newBuilder().addAllCollections(collections.list()).build());
  }
}
