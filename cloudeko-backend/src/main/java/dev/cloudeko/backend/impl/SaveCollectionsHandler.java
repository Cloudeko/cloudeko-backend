package dev.cloudeko.backend.impl;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.SaveCollectionsRequest;
import dev.cloudeko.backend.migration.internal.CollectionService;
import io.vertx.core.Future;

class SaveCollectionsHandler extends UnaryHandler<SaveCollectionsRequest, Empty> {

  private final CollectionService collections;

  SaveCollectionsHandler(CollectionService collections) {
    this.collections = collections;
  }

  @Override
  protected Future<Empty> respond(SaveCollectionsRequest request) {
    return collections.save(getConnection().getService(), request.getCollectionsList()).map(
        Empty.getDefaultInstance());
  }
}
