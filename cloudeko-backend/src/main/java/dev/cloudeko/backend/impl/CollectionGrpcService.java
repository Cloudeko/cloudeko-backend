package dev.cloudeko.backend.impl;

import com.google.protobuf.Descriptors.ServiceDescriptor;
import dev.cloudeko.backend.api.v1.CollectionServiceGrpcService;
import dev.cloudeko.backend.migration.internal.CollectionService;
import io.vertx.core.Handler;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.common.ServiceName;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.Service;
import java.util.List;

class CollectionGrpcService implements Service {

  private final CollectionService collections;

  CollectionGrpcService(CollectionService collections) {
    this.collections = collections;
  }

  @Override
  public ServiceName name() {
    return CollectionServiceGrpcService.SERVICE_NAME;
  }

  @Override
  public ServiceDescriptor descriptor() {
    return CollectionServiceGrpcService.SERVICE_DESCRIPTOR;
  }

  @Override
  public List<ServiceMethod<?, ?>> methods() {
    return CollectionServiceGrpcService.all();
  }

  @Override
  @SuppressWarnings("unchecked")
  public <Request, Response> Handler<GrpcServerRequest<Request, Response>> handler(
      ServiceMethod<Request, Response> method) {
    Handler<?> handler = switch (method.methodName()) {
      case "SaveCollections" -> new SaveCollectionsHandler(collections);
      case "GetCollection" -> new GetCollectionHandler(collections);
      case "ListCollections" -> new ListCollectionsHandler(collections);
      case "DeleteCollection" -> new DeleteCollectionHandler(collections);
      default -> throw new IllegalArgumentException("The service has no method '" + method.methodName() + "'.");
    };
    return (Handler<GrpcServerRequest<Request, Response>>) handler;
  }
}
