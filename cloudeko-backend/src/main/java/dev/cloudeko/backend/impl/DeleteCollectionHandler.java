package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.DeleteCollectionRequest;
import dev.cloudeko.backend.migration.internal.CollectionService;
import io.vertx.core.Future;

class DeleteCollectionHandler extends UnaryHandler<DeleteCollectionRequest, Empty> {

  private final CollectionService collections;

  DeleteCollectionHandler(CollectionService collections) {
    this.collections = collections;
  }

  @Override
  protected Future<Empty> respond(DeleteCollectionRequest request) {
    return collections.delete(getConnection().getService(), request.getName()).map(Empty.getDefaultInstance());
  }
}
