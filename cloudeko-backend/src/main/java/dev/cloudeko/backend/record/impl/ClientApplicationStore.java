package dev.cloudeko.backend.record.impl;

import com.nimbusds.oauth2.sdk.client.RedirectURIValidator;
import dev.cloudeko.backend.access.internal.ResourceName;
import dev.cloudeko.backend.collection.internal.RecordBackend;
import dev.cloudeko.backend.collection.internal.StoredRecord;
import dev.cloudeko.backend.openid.internal.ClientApplicationService;
import dev.cloudeko.backend.storage.internal.ClientSecretBackend;
import dev.cloudeko.backend.storage.v1.ClientApplicationEntity;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;

class ClientApplicationStore extends RecordStore {
  private final ClientSecretBackend secrets;

  ClientApplicationStore(RecordBackend records, StoreCatalog stores, ClientSecretBackend secrets) {
    super(records, stores);
    this.secrets = secrets;
  }

  @Override
  void checkId(String id) {
    new ResourceName(getName(), id).checkValid();
  }

  @Override
  Future<StoredRecord> insert(WriteBatch batch, StoredRecord record) {
    checkValid(record);
    return super.insert(batch, record);
  }

  @Override
  Future<List<StoredRecord>> update(WriteBatch batch, List<StoredRecord> storedRecords, ChangeSet changes) {
    return super.update(batch, storedRecords, changes).compose(newRecords -> {
      newRecords.forEach(this::checkValid);
      return Future.succeededFuture(newRecords);
    });
  }

  @Override
  Future<Void> deleteEntities(WriteBatch batch, List<StoredRecord> storedRecords) {
    Future<Void> work = Future.succeededFuture();
    for (StoredRecord record : storedRecords) {
      work = work.compose(_ -> secrets.deleteById(record.getId())).mapEmpty();
    }
    return work.compose(_ -> super.deleteEntities(batch, storedRecords));
  }

  private void checkValid(StoredRecord record) {
    ClientApplicationEntity client = (ClientApplicationEntity) record.entity();
    client.getScopesList().stream().filter(scope -> !ClientApplicationService.SCOPES.contains(scope)).findFirst()
        .ifPresent(scope -> {
          throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Scope '" + scope + "' does not exist. The scopes are '"
              + String.join("', '", ClientApplicationService.SCOPES) + "'.");
        });
    client.getRedirectUrlsList().stream().filter(url -> !isRedirectUrlValid(url)).findFirst().ifPresent(url -> {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Redirect URL '" + url
          + "' must be absolute, without a fragment and without the parameters 'code', 'response', and 'state'.");
    });
  }

  private boolean isRedirectUrlValid(String url) {
    try {
      URI uri = new URI(url);
      RedirectURIValidator.ensureLegal(uri);
      return uri.isAbsolute() && !uri.isOpaque();
    } catch (URISyntaxException | IllegalArgumentException _) {
      return false;
    }
  }
}
